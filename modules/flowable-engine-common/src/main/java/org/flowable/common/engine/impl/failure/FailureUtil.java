/* Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.flowable.common.engine.impl.failure;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.flowable.common.engine.api.FlowableClassLoadingException;
import org.flowable.common.engine.api.FlowableConflictException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableForbiddenException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.FlowableTaskAlreadyClaimedException;
import org.flowable.common.engine.api.ScriptLocation;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Helpers for the failure code and failure details of a {@link FlowableException}.
 */
public class FailureUtil {

    protected static final Logger LOGGER = LoggerFactory.getLogger(FailureUtil.class);

    public static FlowableFailureDetail createDetail(String code, String message, VariableContainer container, FailureDetailEnhancer enhancer) {
        FlowableFailureDetail detail = new FlowableFailureDetail(code, message);
        enhance(detail, container, enhancer);
        return detail;
    }

    public static ExpressionFailureDetail createExpressionDetail(String code, String message, VariableContainer container, FailureDetailEnhancer enhancer) {
        ExpressionFailureDetail detail = new ExpressionFailureDetail(code, message, container);
        enhance(detail, container, enhancer);
        return detail;
    }

    protected static void enhance(FlowableFailureDetail detail, VariableContainer container, FailureDetailEnhancer enhancer) {
        if (enhancer != null) {
            try {
                enhancer.enhance(detail, container);
            } catch (RuntimeException e) {
                // Resolving the location must never hide the failure that is being described
                detail.setDefinition(null);
                detail.setElement(null);
                LOGGER.debug("Could not resolve the location of the failure with code {}", detail.getCode(), e);
            }
        }
    }

    /**
     * Sets the line and the column of the script that has called the code which has thrown the exception, when the script engine tells it.
     */
    public static void setScriptLocation(FlowableFailureDetail detail, Throwable exception) {
        for (Throwable suppressed : exception.getSuppressed()) {
            if (suppressed instanceof ScriptLocation location && location.getLine() != null) {
                detail.setLine(location.getLine());
                detail.setColumn(location.getColumn());
                return;
            }
        }
    }

    /**
     * An exception that has a failure code but no details, e.g. a custom code set by the code that throws it, keeps its code and gets the detail.
     */
    public static void setFailureIfMissing(FlowableException e, String failureCode, FlowableFailureDetail detail) {
        if (e.getFailureCode() == null) {
            e.setFailureCode(failureCode);
        }
        if (e.getFailureDetails().isEmpty()) {
            e.setFailureDetails(Collections.singletonList(detail));
        }
    }

    /**
     * Whether the failure was set by an expression that was evaluated with the given container,
     * and not by something else that the expression has invoked.
     */
    public static boolean isFailureOfExpression(FlowableException e, VariableContainer container) {
        return getExpressionDetail(e, container) != null;
    }

    /**
     * For an expression that is evaluated with another container than the one of the element on which it is modeled,
     * e.g. an out parameter of a call activity is evaluated with the child instance.
     *
     * @param evaluationContainer the container with which the expression was evaluated
     * @param modelContainer the container of the element on which the expression is modeled
     */
    public static void relocateExpressionFailure(FlowableException e, VariableContainer evaluationContainer, VariableContainer modelContainer,
            FailureDetailEnhancer enhancer) {

        ExpressionFailureDetail detail = getExpressionDetail(e, evaluationContainer);
        if (detail != null) {
            detail.setDefinition(null);
            detail.setElement(null);
            enhance(detail, modelContainer, enhancer);
        }
    }

    protected static ExpressionFailureDetail getExpressionDetail(FlowableException e, VariableContainer container) {
        List<FlowableFailureDetail> details = e.getFailureDetails();
        if (details == null) {
            return null;
        }

        if (details.size() == 1 && (details.get(0) instanceof ExpressionFailureDetail detail)) {
            return detail.isEvaluatedWith(container) ? detail : null;
        }
        return null;
    }

    public static void copyFailure(FlowableException source, FlowableException target) {
        if (source.getFailureCode() != null && target.getFailureCode() == null) {
            target.setFailureCode(source.getFailureCode());
            target.setFailureDetails(source.getFailureDetails());
        }
    }

    /**
     * For code that wraps an exception to add context with a message, without losing its failure.
     * The wrapper is a client exception with the copied failure when the cause has a failure code and is a client exception or a business error.
     * Otherwise it is a plain {@link FlowableException}, an unexpected failure must not become a client error.
     * The wrapper is never a {@link BusinessError}, so that code further up which catches business errors does not catch it.
     * The service tasks with an expression or a delegate expression still find a business error, because they search the cause chain.
     */
    public static FlowableException wrap(String message, FlowableException cause) {
        if (cause.getFailureCode() != null && (isClientException(cause) || cause instanceof BusinessError)) {
            FlowableIllegalStateException exception = new FlowableIllegalStateException(message, cause);
            copyFailure(cause, exception);
            return exception;
        }
        return new FlowableException(message, cause);
    }

    /**
     * For an exception of a shared component that only knows a value, e.g. a business calendar. The value is not in its message, it can come from a variable.
     * Adds where the value is configured to the message. An exception with a failure code or of another type already describes its problem and is returned as it is.
     *
     * @param modelText the value or expression as it is written in the model, or null when there is none
     * @param container the container of the element on which it is configured
     */
    public static FlowableException addModelContext(FlowableException e, String modelText, VariableContainer container) {
        if (e.getClass() != FlowableIllegalArgumentException.class || e.getFailureCode() != null) {
            return e;
        }
        // Replaces the exception instead of wrapping it, a script task only rethrows the root cause
        FlowableIllegalArgumentException exception = new FlowableIllegalArgumentException(
                e.getMessage() + (modelText == null ? "" : ": " + modelText) + " for " + container, e.getCause());
        exception.setStackTrace(e.getStackTrace());
        return exception;
    }

    /**
     * For definitions of the same deployment that share a key.
     */
    public static FlowableIllegalArgumentException createDuplicateDefinitionKeyFailure(String message, String key, String name, String definitionType) {
        FlowableIllegalArgumentException exception = new FlowableIllegalArgumentException(message);
        exception.setFailureCode(FlowableFailureCodes.VALIDATION_FAILED);
        FlowableFailureDetail detail = new FlowableFailureDetail(FlowableFailureCodes.DETAIL_DUPLICATE_DEFINITION_KEY, message);
        detail.setDefinition(new FlowableFailureDefinition(null, key, name, definitionType));
        exception.setFailureDetails(Collections.singletonList(detail));
        return exception;
    }

    /**
     * The exceptions that are mapped to a client error by the REST API.
     */
    public static boolean isClientException(FlowableException e) {
        return e instanceof FlowableIllegalArgumentException
                || e instanceof FlowableIllegalStateException
                || e instanceof FlowableObjectNotFoundException
                || e instanceof FlowableForbiddenException
                || e instanceof FlowableConflictException
                || e instanceof FlowableTaskAlreadyClaimedException;
    }

    /**
     * The outermost {@link FlowableException} with a failure code in the cause chain, otherwise the root cause.
     */
    public static Throwable findRelevantFailure(Throwable e) {
        // The visited throwables guard against a cyclic cause chain
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = e;
        visited.add(current);
        while (!(current instanceof FlowableException flowableException && flowableException.getFailureCode() != null)) {
            Throwable cause = current.getCause();
            if (cause == null || !visited.add(cause)) {
                break;
            }
            current = cause;
        }
        return current;
    }

    /**
     * For an instance that cannot continue because of the way its definition is modeled.
     */
    public static FlowableIllegalStateException createFailure(String message, Throwable cause, String failureCode, FlowableFailureDetail detail) {
        FlowableIllegalStateException exception = new FlowableIllegalStateException(message, cause);
        exception.setFailureCode(failureCode);
        exception.setFailureDetails(Collections.singletonList(detail));
        return exception;
    }

    /**
     * The exception to throw when a class from a definition could not be instantiated.
     * A class that does not exist or that has no public constructor without arguments is a problem of the definition,
     * any other exception is returned as it is.
     */
    public static FlowableException createInstantiationFailure(FlowableException exception, VariableContainer container, FailureDetailEnhancer enhancer) {
        if (exception.getCause() instanceof FlowableClassLoadingException classLoadingException
                && classLoadingException.getCause() instanceof ClassNotFoundException) {
            return createFailure(exception.getMessage(), classLoadingException, FlowableFailureCodes.EXECUTION_FAILED,
                    createDetail(FlowableFailureCodes.DETAIL_CLASS_NOT_FOUND, "Class '" + classLoadingException.getClassName() + "' was not found",
                            container, enhancer));
        }
        if (exception.getCause() instanceof NoSuchMethodException || exception.getCause() instanceof InstantiationException
                || exception.getCause() instanceof IllegalAccessException) {
            return new FlowableIllegalStateException(exception.getMessage(), exception.getCause());
        }
        return exception;
    }

    /**
     * An expression is parsed without a container, so a syntax error does not know where the expression is modeled.
     */
    public static void addMissingSyntaxErrorLocation(Throwable failure, VariableContainer container, FailureDetailEnhancer enhancer) {
        FlowableFailureDetail detail = getSyntaxErrorWithoutLocation(failure);
        if (detail != null && container != null) {
            enhance(detail, container, enhancer);
        }
    }

    /**
     * The detail of an expression that could not be parsed, or null when it is another failure or the location is already known.
     */
    public static FlowableFailureDetail getSyntaxErrorWithoutLocation(Throwable failure) {
        if (failure instanceof FlowableException exception && exception.getFailureDetails().size() == 1) {
            FlowableFailureDetail detail = exception.getFailureDetails().get(0);
            if (FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX.equals(detail.getCode()) && detail.getDefinition() == null) {
                return detail;
            }
        }
        return null;
    }
}

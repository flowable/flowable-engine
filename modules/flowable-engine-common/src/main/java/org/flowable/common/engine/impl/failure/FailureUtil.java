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

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableForbiddenException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.FlowableTaskAlreadyClaimedException;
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

    public static void setFailureIfMissing(FlowableException e, String failureCode, FlowableFailureDetail detail) {
        if (e.getFailureCode() == null) {
            e.setFailureCode(failureCode);
            e.setFailureDetails(Collections.singletonList(detail));
        }
    }

    /**
     * Whether the failure was set by an expression that was evaluated with the given container,
     * and not by something else that the expression has invoked.
     */
    public static boolean isFailureOfExpression(FlowableException e, VariableContainer container) {
        ExpressionFailureDetail detail = getExpressionDetail(e);
        return detail != null && detail.isEvaluatedWith(container);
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

        if (isFailureOfExpression(e, evaluationContainer)) {
            ExpressionFailureDetail detail = getExpressionDetail(e);
            detail.setDefinition(null);
            detail.setElement(null);
            enhance(detail, modelContainer, enhancer);
        }
    }

    protected static ExpressionFailureDetail getExpressionDetail(FlowableException e) {
        List<FlowableFailureDetail> details = e.getFailureDetails();
        return details != null && details.size() == 1 && details.get(0) instanceof ExpressionFailureDetail detail ? detail : null;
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
     * The exceptions that are mapped to a client error by the REST API.
     */
    public static boolean isClientException(FlowableException e) {
        return e instanceof FlowableIllegalArgumentException
                || e instanceof FlowableIllegalStateException
                || e instanceof FlowableObjectNotFoundException
                || e instanceof FlowableForbiddenException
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

}

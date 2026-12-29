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

package org.flowable.common.engine.impl.el;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.failure.ExpressionFailureDetail;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.common.engine.impl.failure.FailureUtil;
import org.flowable.common.engine.impl.javax.el.ELCoercionException;
import org.flowable.common.engine.impl.javax.el.ELContext;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.common.engine.impl.javax.el.ELInvocationException;
import org.flowable.common.engine.impl.javax.el.MethodNotFoundException;
import org.flowable.common.engine.impl.javax.el.PropertyNotFoundException;
import org.flowable.common.engine.impl.javax.el.PropertyNotWritableException;
import org.flowable.common.engine.impl.javax.el.ValueExpression;

/**
 * Expression implementation backed by a JUEL {@link ValueExpression}.
 *
 * @author Frederik Heremans
 * @author Joram Barrez
 */
public class JuelExpression implements Expression {

    private static final long serialVersionUID = 1L;
    
    protected String expressionText;
    protected ValueExpression valueExpression;
    protected ExpressionManager expressionManager;

    public JuelExpression(ExpressionManager expressionManager, ValueExpression valueExpression, String expressionText) {
        this.valueExpression = valueExpression;
        this.expressionText = expressionText;
        this.expressionManager = expressionManager;
    }
    
    @Override
    public Object getValue(VariableContainer variableContainer) {
        ELContext elContext = expressionManager.getElContext(variableContainer);
        Object originalVariableContainer = elContext.getContext(VariableContainer.class);
        elContext.putContext(VariableContainer.class, variableContainer);
        Object originalValueContext = elContext.getContext(EvaluationState.class);
        elContext.putContext(EvaluationState.class, EvaluationState.READ);
        try {
            return resolveGetValueExpression(elContext);
        } catch (Exception e) {
            throw translateException(e, variableContainer);
        } finally {
            elContext.putContext(EvaluationState.class, originalValueContext);
            elContext.putContext(VariableContainer.class, originalVariableContainer);
        }
    }

    protected Object resolveGetValueExpression(ELContext elContext) {
        return valueExpression.getValue(elContext);
    }

    @Override
    public void setValue(Object value, VariableContainer variableContainer) {
        ELContext elContext = expressionManager.getElContext(variableContainer);
        Object originalVariableContainer = elContext.getContext(VariableContainer.class);
        elContext.putContext(VariableContainer.class, variableContainer);
        Object originalValueContext = elContext.getContext(EvaluationState.class);
        elContext.putContext(EvaluationState.class, EvaluationState.WRITE);

        try {
            resolveSetValueExpression(value, elContext);
        } catch (Exception e) {
            throw translateException(e, variableContainer);
        } finally {
            elContext.putContext(EvaluationState.class, originalValueContext);
            elContext.putContext(VariableContainer.class, originalVariableContainer);
        }
    }

    protected void resolveSetValueExpression(Object value, ELContext elContext) {
        valueExpression.setValue(elContext, value);
    }

    /**
     * Distinguishes between a wrong expression (a {@link FlowableIllegalStateException} with failure details)
     * and an unexpected failure of the code invoked by the expression (a plain {@link FlowableException}).
     */
    protected FlowableException translateException(Exception e, VariableContainer variableContainer) {
        // Only the top level exception says something about this expression.
        // The same exception types thrown by invoked code are the cause of an ELInvocationException.
        if (e instanceof PropertyNotFoundException propertyNotFoundException) {
            return createNotFoundException("property", FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                    propertyNotFoundException.getPropertyName(), variableContainer, e);
        }
        if (e instanceof MethodNotFoundException methodNotFoundException) {
            return createNotFoundException("method", FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_METHOD,
                    methodNotFoundException.getMethodName(), variableContainer, e);
        }

        FlowableException flowableException = findFlowableException(e);
        boolean clientException = FailureUtil.isClientException(flowableException);
        if (flowableException != null) {
            if (flowableException.getFailureCode() != null) {
                return flowableException;
            }
            if (flowableException instanceof BusinessError businessError) {
                // It is not known here whether an event or a fault sentry catches the error, therefore it stays the same exception
                setUnhandledFailure(businessError, variableContainer);
                return businessError;
            }
            if (flowableException == e && !clientException) {
                return flowableException;
            }
        }

        String message = "Error while evaluating expression: " + expressionText + " with " + variableContainer;
        String genericDetailMessage = "Error while evaluating expression '" + expressionText + "'";
        if (clientException) {
            String causeMessage = flowableException.getMessage();
            if (causeMessage == null) {
                return createExpressionFailedException(message, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED,
                        genericDetailMessage, variableContainer, e);
            }
            return createExpressionFailedException(message + ": " + causeMessage, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED,
                    causeMessage, variableContainer, e);
        }

        if (e instanceof ELCoercionException coercionException) {
            // The message of the exception contains the value, therefore only the types are used
            return createExpressionFailedException(message, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                    "Cannot convert " + getTypeName(coercionException.getSourceType()) + " to " + getTypeName(coercionException.getTargetType())
                            + " in expression '" + expressionText + "'", variableContainer, e);
        }
        if (e instanceof PropertyNotWritableException
                || (e instanceof ELException && !(e instanceof ELInvocationException) && e.getCause() == null)) {
            return createExpressionFailedException(message, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                    genericDetailMessage, variableContainer, e);
        }

        // Everything else, including an ELException with an unknown cause, is unexpected and must not be reported as a wrong expression
        return new FlowableException(message, e);
    }

    protected FlowableException createNotFoundException(String type, String detailCode, String name, VariableContainer variableContainer, Exception cause) {
        String message = "Unknown " + type + " used in expression: " + expressionText + " with " + variableContainer;
        String detailMessage = "Unknown " + type + " used in expression '" + expressionText + "'";
        // For expressions such as ${map[key]} the name is the value of a variable, which must not be exposed
        if (name != null && expressionText.contains(name)) {
            message += " (" + type + " '" + name + "')";
            detailMessage = "Unknown " + type + " '" + name + "' used in expression '" + expressionText + "'";
        }
        return createExpressionFailedException(message, detailCode, detailMessage, variableContainer, cause);
    }

    protected FlowableException createExpressionFailedException(String message, String detailCode, String detailMessage,
            VariableContainer variableContainer, Exception cause) {

        FlowableIllegalStateException exception = new FlowableIllegalStateException(message, cause);
        FailureUtil.setFailureIfMissing(exception, FlowableFailureCodes.EXPRESSION_FAILED,
                FailureUtil.createExpressionDetail(detailCode, detailMessage, variableContainer, getFailureDetailEnhancer()));
        return exception;
    }

    protected void setUnhandledFailure(BusinessError error, VariableContainer variableContainer) {
        String detailMessage = StringUtils.isEmpty(error.getMessage())
                ? "Business error with code '" + error.getErrorCode() + "' thrown by expression '" + expressionText + "'"
                : error.getMessage();
        ExpressionFailureDetail detail = FailureUtil.createExpressionDetail(FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED, detailMessage,
                variableContainer, getFailureDetailEnhancer());
        if (detail.getDefinition() != null) {
            // Without a location, e.g. for the expression of a decision, the failure is left to the engine that propagates the error
            FailureUtil.setFailureIfMissing(error, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, detail);
        }
    }

    protected FailureDetailEnhancer getFailureDetailEnhancer() {
        return expressionManager instanceof DefaultExpressionManager defaultExpressionManager
                ? defaultExpressionManager.getFailureDetailEnhancer() : null;
    }

    protected String getTypeName(Class<?> type) {
        // Anonymous classes do not have a simple name
        String simpleName = type.getSimpleName();
        return simpleName.isEmpty() ? type.getName() : simpleName;
    }

    /**
     * Only looks through {@link ELException}s, anything else is a failure of the invoked code itself.
     */
    protected FlowableException findFlowableException(Exception e) {
        Throwable current = e;
        while (current instanceof ELException) {
            current = current.getCause();
        }
        return current instanceof FlowableException flowableException ? flowableException : null;
    }

    @Override
    public String toString() {
        if (valueExpression != null) {
            return valueExpression.getExpressionString();
        }
        return super.toString();
    }

    @Override
    public String getExpressionText() {
        return expressionText;
    }

}

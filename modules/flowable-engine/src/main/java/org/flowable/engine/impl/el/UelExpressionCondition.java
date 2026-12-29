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

package org.flowable.engine.impl.el;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.impl.Condition;
import org.flowable.engine.impl.failure.ProcessFailureUtil;
import org.flowable.engine.impl.util.ProcessDefinitionUtil;

/**
 * {@link Condition} that resolves an UEL expression at runtime.
 * 
 * @author Joram Barrez
 * @author Frederik Heremans
 */
public class UelExpressionCondition implements Condition {

    protected Expression expression;

    public UelExpressionCondition(Expression expression) {
        this.expression = expression;
    }

    @Override
    public boolean evaluate(String elementId, DelegateExecution execution) {
        Object result = expression.getValue(execution);

        if (result == null) {
            throw createFailure("condition expression returns null (elementId: " + elementId + ") for " + execution, elementId, execution);
        }
        if (!(result instanceof Boolean)) {
            throw createFailure("condition expression returns non-Boolean (elementId: " + elementId + "): " + result + " (" + result.getClass().getName() + ") for "
                    + execution, elementId, execution);
        }
        return (Boolean) result;
    }

    protected FlowableException createFailure(String message, String elementId, DelegateExecution execution) {
        // The value is not in the detail, it can come from a variable
        return ProcessFailureUtil.createFailure(message, FlowableFailureCodes.EXPRESSION_FAILED, FlowableFailureCodes.DETAIL_EXPRESSION_NOT_BOOLEAN,
                "Expression '" + expression.getExpressionText() + "' does not return true or false", execution,
                ProcessDefinitionUtil.getProcess(execution.getProcessDefinitionId()).getFlowElement(elementId, true));
    }

}

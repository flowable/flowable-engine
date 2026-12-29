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

package org.flowable.dmn.engine.impl.el;

import java.util.Map;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.impl.el.VariableContainerWrapper;
import org.flowable.common.engine.impl.failure.FailureUtil;

/**
 * Resolves an boolean EL expression at runtime.
 * 
 * @author Joram Barrez
 * @author Tijs Rademakers
 */
public class RuleExpressionCondition {

    protected Expression expression;

    public RuleExpressionCondition(Expression expression) {
        this.expression = expression;
    }

    public boolean evaluate(Map<String, Object> variables, ELExecutionContext executionContext) {
        VariableContainerWrapper variableContainer = new VariableContainerWrapper(variables);
        variableContainer.setInstanceId(executionContext.getInstanceId());
        variableContainer.setScopeType(executionContext.getScopeType());
        variableContainer.setTenantId(executionContext.getTenantId());

        Object result = expression.getValue(variableContainer);

        if (result == null) {
            throw createFailure("condition expression returns null");
        }
        if (!(result instanceof Boolean)) {
            throw createFailure("condition expression returns non-Boolean: " + result + " (" + result.getClass().getName() + ")");
        }
        return (Boolean) result;
    }

    protected FlowableException createFailure(String message) {
        // The value is not in the detail, it can come from a variable
        return FailureUtil.createFailure(message, null, FlowableFailureCodes.EXPRESSION_FAILED,
                new FlowableFailureDetail(FlowableFailureCodes.DETAIL_EXPRESSION_NOT_BOOLEAN,
                        "Expression '" + expression.getExpressionText() + "' does not return true or false"));
    }

}

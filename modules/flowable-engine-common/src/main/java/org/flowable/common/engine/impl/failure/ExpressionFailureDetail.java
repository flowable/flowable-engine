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

import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.variable.VariableContainer;

/**
 * A detail set by the evaluation of an expression. The engine can know more about the failure than the expression,
 * e.g. that the expression belongs to a sequence flow. The variable container tells whether the failure is the one of
 * the expression evaluated by the engine, or the more precise one of something that the expression has invoked.
 */
public class ExpressionFailureDetail extends FlowableFailureDetail {

    private static final long serialVersionUID = 1L;

    protected transient VariableContainer variableContainer;

    public ExpressionFailureDetail(String code, String message, VariableContainer variableContainer) {
        super(code, message);
        this.variableContainer = variableContainer;
    }

    /**
     * There is no getter for the container, the details can be serialized and must not expose variables.
     */
    public boolean isEvaluatedWith(VariableContainer container) {
        return variableContainer == container;
    }
}

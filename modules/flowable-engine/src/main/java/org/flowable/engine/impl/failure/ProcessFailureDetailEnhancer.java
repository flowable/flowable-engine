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
package org.flowable.engine.impl.failure;

import org.flowable.bpmn.model.FlowElement;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.impl.util.ProcessDefinitionUtil;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.task.api.TaskInfo;

/**
 * Fills in the process definition and the flow element in which a failure happened.
 */
public class ProcessFailureDetailEnhancer implements FailureDetailEnhancer {

    @Override
    public void enhance(FlowableFailureDetail detail, VariableContainer variableContainer) {
        if (variableContainer instanceof DelegateExecution execution) {
            setLocation(detail, execution.getProcessDefinitionId(), execution.getCurrentActivityId());
        } else if (variableContainer instanceof TaskInfo task && task.getProcessDefinitionId() != null) {
            // Standalone tasks and tasks of a case do not have a process definition
            setLocation(detail, task.getProcessDefinitionId(), task.getTaskDefinitionKey());
        } else if (variableContainer instanceof DefinitionVariableContainer definitionContainer && ScopeTypes.BPMN.equals(definitionContainer.getScopeType())) {
            setDefinition(detail, definitionContainer.getDefinitionId());
        }
    }

    protected void setDefinition(FlowableFailureDetail detail, String processDefinitionId) {
        // A definition that is being deployed is not in the cache yet. Therefore it must not be looked up through the cache,
        // that would deploy and cache it again although the deployment is rolled back.
        ProcessDefinition processDefinition = CommandContextUtil.getProcessDefinitionEntityManager().findById(processDefinitionId);
        boolean beingDeployed = CommandContextUtil.getDeploymentEntityManager().findById(processDefinition.getDeploymentId()).isNew();
        detail.setDefinition(new FlowableFailureDefinition(beingDeployed ? null : processDefinition.getId(), processDefinition.getKey(),
                processDefinition.getName(), ScopeTypes.BPMN));
    }

    protected void setLocation(FlowableFailureDetail detail, String processDefinitionId, String elementId) {
        ProcessDefinition processDefinition = ProcessDefinitionUtil.getProcessDefinition(processDefinitionId);
        detail.setDefinition(new FlowableFailureDefinition(processDefinition.getId(), processDefinition.getKey(),
                processDefinition.getName(), ScopeTypes.BPMN));

        if (elementId != null) {
            // The name has to come from the model, the one of a task can contain resolved variable values
            FlowElement flowElement = ProcessDefinitionUtil.getProcess(processDefinitionId).getFlowElement(elementId, true);
            detail.setElement(new FlowableFailureElement(elementId, flowElement != null ? flowElement.getName() : null));
        }
    }

}

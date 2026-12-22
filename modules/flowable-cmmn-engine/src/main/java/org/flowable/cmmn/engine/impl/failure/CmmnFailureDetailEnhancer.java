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
package org.flowable.cmmn.engine.impl.failure;

import org.flowable.cmmn.api.delegate.DelegatePlanItemInstance;
import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.engine.impl.repository.CaseDefinitionUtil;
import org.flowable.cmmn.engine.impl.util.CmmnFaultVariableContainer;
import org.flowable.cmmn.engine.impl.util.CommandContextUtil;
import org.flowable.cmmn.model.PlanItemDefinition;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.task.api.TaskInfo;

/**
 * Fills in the case definition and the plan item definition in which a failure happened.
 */
public class CmmnFailureDetailEnhancer implements FailureDetailEnhancer {

    @Override
    public void enhance(FlowableFailureDetail detail, VariableContainer variableContainer) {
        if (variableContainer instanceof DelegatePlanItemInstance planItemInstance) {
            setLocation(detail, planItemInstance.getCaseDefinitionId(), planItemInstance.getPlanItemDefinitionId());
        } else if (variableContainer instanceof TaskInfo task) {
            // Standalone tasks and tasks of a process do not have a case definition
            if (ScopeTypes.CMMN.equals(task.getScopeType())) {
                setLocation(detail, task.getScopeDefinitionId(), task.getTaskDefinitionKey());
            }
        } else if (variableContainer instanceof CaseInstance caseInstance) {
            setLocation(detail, caseInstance.getCaseDefinitionId(), null);
        } else if (variableContainer instanceof CmmnFaultVariableContainer faultVariableContainer) {
            enhance(detail, faultVariableContainer.getDelegateContainer());
        } else if (variableContainer instanceof DefinitionVariableContainer definitionContainer && ScopeTypes.CMMN.equals(definitionContainer.getScopeType())) {
            setDefinition(detail, definitionContainer.getDefinitionId());
        }
    }

    protected void setDefinition(FlowableFailureDetail detail, String caseDefinitionId) {
        // A definition that is being deployed is not in the cache yet. Therefore it must not be looked up through the cache,
        // that would deploy and cache it again although the deployment is rolled back.
        CaseDefinition caseDefinition = CommandContextUtil.getCaseDefinitionEntityManager().findById(caseDefinitionId);
        boolean beingDeployed = CommandContextUtil.getCmmnDeploymentEntityManager().findById(caseDefinition.getDeploymentId()).isNew();
        detail.setDefinition(new FlowableFailureDefinition(beingDeployed ? null : caseDefinition.getId(), caseDefinition.getKey(),
                caseDefinition.getName(), ScopeTypes.CMMN));
    }

    protected void setLocation(FlowableFailureDetail detail, String caseDefinitionId, String elementId) {
        CaseDefinition caseDefinition = CaseDefinitionUtil.getCaseDefinition(caseDefinitionId);
        detail.setDefinition(new FlowableFailureDefinition(caseDefinition.getId(), caseDefinition.getKey(),
                caseDefinition.getName(), ScopeTypes.CMMN));

        if (elementId != null) {
            // The name has to come from the model, the one of a task or plan item instance can contain resolved variable values
            PlanItemDefinition planItemDefinition = CaseDefinitionUtil.getCmmnModel(caseDefinitionId).findPlanItemDefinition(elementId);
            detail.setElement(new FlowableFailureElement(elementId, planItemDefinition != null ? planItemDefinition.getName() : null));
        }
    }

}

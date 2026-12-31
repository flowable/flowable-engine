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
package org.flowable.engine.test.el;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.engine.form.FormProperty;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.test.Deployment;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.job.api.Job;
import org.junit.jupiter.api.Test;

/**
 * Tests the expressions of a process definition that are evaluated with a {@link DefinitionVariableContainer}, because there is no execution.
 */
class DefinitionVariableContainerExpressionTest extends PluggableFlowableTestCase {

    @Test
    @Deployment
    void candidateStarters() {
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        assertThat(repositoryService.getIdentityLinksForProcessDefinition(processDefinition.getId()))
                .extracting(IdentityLink::getUserId, IdentityLink::getGroupId)
                .containsExactlyInAnyOrder(
                        tuple("candidateProcessUser", null),
                        tuple(null, "candidateProcessGroup")
                );
    }

    @Test
    @Deployment
    void defaultValueOfStartFormProperty() {
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        assertThat(formService.getStartFormData(processDefinition.getId()).getFormProperties())
                .extracting(FormProperty::getId, FormProperty::getValue)
                .containsExactly(tuple("reference", processDefinition.getId()));
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/event/StartEventExpressionWithDefinitionContainerTest.testTimerStartEventExpressionResolvesAtDeployment.bpmn20.xml",
            tenantId = "tenantA")
    void rescheduledTimerStartEvent() {
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();
        Job timerJob = managementService.createTimerJobQuery().singleResult();

        managementService.rescheduleTimeDurationJob(timerJob.getId(), "${variableContainer.definitionKey == 'timerExpressionProcess' ? 'PT3H' : 'PT4H'}");

        Job rescheduledJob = managementService.createTimerJobQuery().singleResult();
        assertThat(rescheduledJob.getId()).isNotEqualTo(timerJob.getId());
        assertThat(rescheduledJob.getProcessDefinitionId()).isEqualTo(processDefinition.getId());
        assertThat(rescheduledJob.getTenantId()).isEqualTo("tenantA");

        managementService.moveTimerToExecutableJob(rescheduledJob.getId());
        managementService.executeJob(rescheduledJob.getId());

        assertThat(runtimeService.createProcessInstanceQuery().processDefinitionId(processDefinition.getId()).count()).isEqualTo(1);
    }

}

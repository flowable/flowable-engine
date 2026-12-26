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

package org.flowable.engine.test.api.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.history.HistoryLevel;
import org.flowable.engine.impl.test.HistoryTestHelper;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.task.Event;
import org.flowable.engine.test.Deployment;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.identitylink.api.IdentityLinkInfo;
import org.flowable.identitylink.api.IdentityLinkType;
import org.flowable.identitylink.api.history.HistoricIdentityLink;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

/**
 * @author Wendel Kerr
 * @author Micha Kiener
 */
public class ProcessInstanceIdentityLinksTest extends PluggableFlowableTestCase {

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testParticipantUserLink() {
        runtimeService.startProcessInstanceByKey("IdentityLinksProcess");

        String processInstanceId = runtimeService.createProcessInstanceQuery().singleResult().getId();

        runtimeService.addParticipantUser(processInstanceId, "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstanceId);
        IdentityLink identityLink = identityLinks.get(0);

        assertThat(identityLink.getGroupId()).isNull();
        assertThat(identityLink.getUserId()).isEqualTo("kermit");
        assertThat(identityLink.getType()).isEqualTo(IdentityLinkType.PARTICIPANT);
        assertThat(identityLink.getProcessInstanceId()).isEqualTo(processInstanceId);

        assertThat(identityLinks).hasSize(1);

        runtimeService.deleteParticipantUser(processInstanceId, "kermit");

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstanceId)).isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testCandidateGroupLink() {
        runtimeService.startProcessInstanceByKey("IdentityLinksProcess");

        String processInstanceId = runtimeService.createProcessInstanceQuery().singleResult().getId();

        runtimeService.addParticipantGroup(processInstanceId, "muppets");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstanceId);
        assertThat(identityLinks)
                .extracting(IdentityLink::getGroupId, IdentityLink::getUserId, IdentityLink::getType, IdentityLink::getProcessInstanceId)
                .containsExactly(tuple("muppets", null, IdentityLinkType.PARTICIPANT, processInstanceId));

        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            List<Event> processInstanceEvents = runtimeService.getProcessInstanceEvents(processInstanceId);
            assertThat(processInstanceEvents)
                    .extracting(Event::getAction)
                    .containsExactly(Event.ACTION_ADD_GROUP_LINK);
            List<String> processInstanceEventMessageParts = processInstanceEvents.get(0).getMessageParts();
            assertThat(processInstanceEventMessageParts)
                    .containsOnly("muppets", IdentityLinkType.PARTICIPANT);
        }

        runtimeService.deleteParticipantGroup(processInstanceId, "muppets");

        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            List<Event> processInstanceEvents = runtimeService.getProcessInstanceEvents(processInstanceId);
            assertThat(processInstanceEvents)
                    .extracting(Event::getAction)
                    .containsExactlyInAnyOrder(Event.ACTION_DELETE_GROUP_LINK, Event.ACTION_ADD_GROUP_LINK);
            List<String> processInstanceEventMessageParts = processInstanceEvents.get(0).getMessageParts();
            assertThat(processInstanceEventMessageParts)
                    .containsOnly("muppets", IdentityLinkType.PARTICIPANT);
        }

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstanceId)).isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testCustomTypeUserLink() {
        runtimeService.startProcessInstanceByKey("IdentityLinksProcess");

        String processInstanceId = runtimeService.createProcessInstanceQuery().singleResult().getId();

        runtimeService.addUserIdentityLink(processInstanceId, "kermit", "interestee");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstanceId);
        assertThat(identityLinks)
                .extracting(IdentityLink::getGroupId, IdentityLink::getUserId, IdentityLink::getType, IdentityLink::getProcessInstanceId)
                .containsExactly(tuple(null, "kermit", "interestee", processInstanceId));

        runtimeService.deleteUserIdentityLink(processInstanceId, "kermit", "interestee");

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstanceId)).isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testCreateAndRemoveUserIdentityLinksInSameCommand() {
        runtimeService.startProcessInstanceByKey("IdentityLinksProcess");

        String processInstanceId = runtimeService.createProcessInstanceQuery().singleResult().getId();

        managementService.executeCommand(commandContext -> {
            runtimeService.addUserIdentityLink(processInstanceId, "kermit", "interested");
            runtimeService.addUserIdentityLink(processInstanceId, "kermit", "custom");
            runtimeService.deleteUserIdentityLink(processInstanceId, "kermit", "interested");
            return null;
        });

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstanceId);

        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getUserId, IdentityLinkInfo::getType, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple("kermit", "custom", processInstanceId)
            );
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testCustomLinkGroupLink() {
        runtimeService.startProcessInstanceByKey("IdentityLinksProcess");

        String processInstanceId = runtimeService.createProcessInstanceQuery().singleResult().getId();

        runtimeService.addGroupIdentityLink(processInstanceId, "muppets", "playing");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstanceId);
        assertThat(identityLinks)
                .extracting(IdentityLink::getGroupId, IdentityLink::getUserId, IdentityLink::getType, IdentityLink::getProcessInstanceId)
                .containsExactly(tuple("muppets", null, "playing", processInstanceId));

        runtimeService.deleteGroupIdentityLink(processInstanceId, "muppets", "playing");

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstanceId)).isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testCreateAndRemoveGroupIdentityLinksInSameCommand() {
        runtimeService.startProcessInstanceByKey("IdentityLinksProcess");

        String processInstanceId = runtimeService.createProcessInstanceQuery().singleResult().getId();

        managementService.executeCommand(commandContext -> {
            runtimeService.addGroupIdentityLink(processInstanceId, "muppets", "playing");
            runtimeService.addGroupIdentityLink(processInstanceId, "muppets", "custom");
            runtimeService.deleteGroupIdentityLink(processInstanceId, "muppets", "playing");
            return null;
        });

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstanceId);
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getGroupId, IdentityLinkInfo::getType, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple("muppets", "custom", processInstanceId)
            );
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessAssignee() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setAssignee(processInstance.getId(), "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.ASSIGNEE, "kermit", null, processInstance.getId())
            );

        runtimeService.removeAssignee(processInstance.getId());

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessAssigneeChange() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setAssignee(processInstance.getId(), "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.ASSIGNEE, "kermit", null, processInstance.getId())
            );

        runtimeService.setAssignee(processInstance.getId(), "denise");

        identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.ASSIGNEE, "denise", null, processInstance.getId())
            );


        runtimeService.removeAssignee(processInstance.getId());
        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessAssigneeRemovalWithEmptyUserId() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setAssignee(processInstance.getId(), "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.ASSIGNEE, "kermit", null, processInstance.getId())
            );

        runtimeService.setAssignee(processInstance.getId(), null);

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessOwner() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setOwner(processInstance.getId(), "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.OWNER, "kermit", null, processInstance.getId())
            );

        runtimeService.removeOwner(processInstance.getId());

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessOwnerChange() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setOwner(processInstance.getId(), "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.OWNER, "kermit", null, processInstance.getId())
            );

        runtimeService.setOwner(processInstance.getId(), "denise");

        identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.OWNER, "denise", null, processInstance.getId())
            );


        runtimeService.removeOwner(processInstance.getId());
        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessOwnerRemovalWithEmptyUserId() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setOwner(processInstance.getId(), "kermit");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.OWNER, "kermit", null, processInstance.getId())
            );

        runtimeService.setOwner(processInstance.getId(), null);

        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessOwnerAndAssignee() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setOwner(processInstance.getId(), "kermit");
        runtimeService.setAssignee(processInstance.getId(), "denise");

        List<IdentityLink> identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactlyInAnyOrder(
                tuple(IdentityLinkType.OWNER, "kermit", null, processInstance.getId()),
                tuple(IdentityLinkType.ASSIGNEE, "denise", null, processInstance.getId())
            );

        runtimeService.removeOwner(processInstance.getId());
        identityLinks = runtimeService.getIdentityLinksForProcessInstance(processInstance.getId());
        assertThat(identityLinks)
            .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
            .containsExactly(
                tuple(IdentityLinkType.ASSIGNEE, "denise", null, processInstance.getId())
            );

        runtimeService.removeAssignee(processInstance.getId());
        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
            .isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/runtime/IdentityLinksProcess.bpmn20.xml")
    public void testProcessOwnerAndAssigneeHistoryEntries() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
            .processDefinitionKey("IdentityLinksProcess")
            .start();

        runtimeService.setOwner(processInstance.getId(), "kermit");
        runtimeService.setAssignee(processInstance.getId(), "denise");

        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            List<HistoricIdentityLink> identityLinks = historyService.getHistoricIdentityLinksForProcessInstance(processInstance.getId());
            assertThat(identityLinks)
                .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
                .containsExactlyInAnyOrder(
                    tuple(IdentityLinkType.OWNER, "kermit", null, processInstance.getId()),
                    tuple(IdentityLinkType.ASSIGNEE, "denise", null, processInstance.getId())
                );
        }

        runtimeService.removeOwner(processInstance.getId());
        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            List<HistoricIdentityLink> identityLinks = historyService.getHistoricIdentityLinksForProcessInstance(processInstance.getId());
            assertThat(identityLinks)
                .extracting(IdentityLinkInfo::getType, IdentityLinkInfo::getUserId, IdentityLinkInfo::getGroupId, IdentityLinkInfo::getProcessInstanceId)
                .containsExactly(
                    tuple(IdentityLinkType.ASSIGNEE, "denise", null, processInstance.getId())
                );
        }

        runtimeService.removeAssignee(processInstance.getId());
        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            assertThat(historyService.getHistoricIdentityLinksForProcessInstance(processInstance.getId()))
                .isEmpty();
        }
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/twoTasksProcess.bpmn20.xml")
    public void testNoDuplicateParticipantForAssignee() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("twoTasksProcess");

        try {
            identityService.setAuthenticatedUserId("kermit");

            Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();
            // Setting the assignee already adds the user as a participant of the process instance
            taskService.setAssignee(task.getId(), "kermit");
            taskService.complete(task.getId());
        } finally {
            identityService.setAuthenticatedUserId(null);
        }

        assertActiveInstanceInvolvesUser(processInstance, "kermit");
        assertThat(runtimeService.getIdentityLinksForProcessInstance(processInstance.getId()))
                .extracting(IdentityLink::getType, IdentityLink::getUserId, IdentityLink::getGroupId)
                .containsExactly(tuple(IdentityLinkType.PARTICIPANT, "kermit", null));
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/twoTasksProcess.bpmn20.xml")
    public void testNoDuplicateParticipantForSameUser() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("twoTasksProcess");

        completeCurrentTaskAs(processInstance, "kermit");
        assertActiveInstanceInvolvesUser(processInstance, "kermit");
        completeCurrentTaskAs(processInstance, "kermit");

        assertProcessEnded(processInstance.getId());

        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            assertThat(historyService.getHistoricIdentityLinksForProcessInstance(processInstance.getId()))
                    .extracting(HistoricIdentityLink::getType, HistoricIdentityLink::getUserId, HistoricIdentityLink::getGroupId)
                    .containsExactly(tuple(IdentityLinkType.PARTICIPANT, "kermit", null));
        }
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/twoTasksProcess.bpmn20.xml")
    public void testParticipantsForDifferentUsers() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("twoTasksProcess");

        completeCurrentTaskAs(processInstance, "kermit");
        assertActiveInstanceInvolvesUser(processInstance, "kermit");
        completeCurrentTaskAs(processInstance, "gonzo");

        assertProcessEnded(processInstance.getId());

        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, processEngineConfiguration)) {
            assertThat(historyService.getHistoricIdentityLinksForProcessInstance(processInstance.getId()))
                    .extracting(HistoricIdentityLink::getType, HistoricIdentityLink::getUserId, HistoricIdentityLink::getGroupId)
                    .containsExactlyInAnyOrder(
                            tuple(IdentityLinkType.PARTICIPANT, "kermit", null),
                            tuple(IdentityLinkType.PARTICIPANT, "gonzo", null)
                    );
        }
    }

    protected void assertActiveInstanceInvolvesUser(ProcessInstance processInstance, String userId) {
        assertThat(runtimeService.createProcessInstanceQuery().involvedUser(userId).list())
                .extracting(ProcessInstance::getId, ProcessInstance::getProcessDefinitionId, ProcessInstance::isEnded)
                .containsExactly(tuple(processInstance.getId(), processInstance.getProcessDefinitionId(), false));
    }

    protected void completeCurrentTaskAs(ProcessInstance processInstance, String userId) {
        try {
            identityService.setAuthenticatedUserId(userId);
            Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();
            taskService.complete(task.getId());
        } finally {
            identityService.setAuthenticatedUserId(null);
        }
    }

    @Test
    public void testSettingOwnerWithWrongProcessId() {
        assertThatThrownBy(() -> runtimeService.setOwner("dummy", "kermit"))
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The process instance with id 'dummy' could not be found as an active process instance.");
    }

    @Test
    public void testSettingAssigneeWithWrongProcessId() {
        assertThatThrownBy(() -> runtimeService.setAssignee("dummy", "kermit"))
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The process instance with id 'dummy' could not be found as an active process instance.");
    }

    @Test
    public void testRemovingOwnerWithWrongProcessId() {
        assertThatThrownBy(() -> runtimeService.removeOwner("dummy"))
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The process instance with id 'dummy' could not be found as an active process instance.");
    }

    @Test
    public void testRemovingAssigneeWithWrongProcessId() {
        assertThatThrownBy(() -> runtimeService.removeAssignee("dummy"))
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The process instance with id 'dummy' could not be found as an active process instance.");
    }
}

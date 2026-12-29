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
package org.flowable.cmmn.test;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.assertj.core.groups.Tuple;
import org.flowable.cmmn.api.CallbackTypes;
import org.flowable.cmmn.api.history.HistoricCaseInstance;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.common.engine.api.FlowableConflictException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.constant.ReferenceTypes;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.history.HistoryLevel;
import org.flowable.common.engine.impl.interceptor.Command;
import org.flowable.common.engine.impl.interceptor.CommandContext;
import org.flowable.engine.impl.ExecutionQueryImpl;
import org.flowable.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.persistence.entity.ExecutionEntityManager;
import org.flowable.engine.impl.test.HistoryTestHelper;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.runtime.ActivityInstance;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.entitylink.api.EntityLink;
import org.flowable.entitylink.api.EntityLinkType;
import org.flowable.entitylink.api.HierarchyType;
import org.flowable.entitylink.api.history.HistoricEntityLink;
import org.flowable.job.api.Job;
import org.flowable.task.api.Task;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.flowable.variable.api.persistence.entity.VariableInstance;
import org.flowable.variable.service.impl.types.JsonType;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import net.javacrumbs.jsonunit.core.Option;

/**
 * @author Tijs Rademakers
 * @author Joram Barrez
 * @author Valentin Zickner
 * @author Filip Hrisafov
 */
public class CaseTaskTest extends AbstractProcessEngineIntegrationTest {

    @Test
    @CmmnDeployment
    public void testCaseTask() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTask");
            List<Task> processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngineTaskService.complete(processTasks.get(0).getId());

            Execution execution = processEngineRuntimeService.createExecutionQuery().onlyChildExecutions()
                    .processInstanceId(processInstance.getId())
                    .singleResult();

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceCallbackId(execution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();

            assertThat(caseInstance).isNotNull();

            Execution caseTaskExecution = processEngineRuntimeService.createExecutionQuery()
                    .executionReferenceId(caseInstance.getId())
                    .executionReferenceType(ReferenceTypes.EXECUTION_CHILD_CASE)
                    .singleResult();
            assertThat(caseTaskExecution).isNotNull();

            List<Task> caseTasks = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).list();
            assertThat(caseTasks).hasSize(1);

            cmmnTaskService.complete(caseTasks.get(0).getId());

            CaseInstance dbCaseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).singleResult();
            assertThat(dbCaseInstance).isNull();

            processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngine.getTaskService().complete(processTasks.get(0).getId());
            assertThat(processEngineRuntimeService.createProcessInstanceQuery().count()).isZero();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
    public void testDeeplyNestedCaseTask() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/nestedCallActivityProcess.bpmn20.xml")
                .addClasspathResource("org/flowable/cmmn/test/oneCallActivityHumanTaskCaseProcess.bpmn20.xml")
                .deploy();

        // nestedCallActivityProcess
        //   - oneCallActivity (CallActivity)
        //    - oneHumanTaskCase (CaseTask)
        //      - humanTask

        try {
            // starting one extra process instance so that there are multiple entity links
            processEngineRuntimeService.startProcessInstanceByKey("nestedCallActivity");

            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("nestedCallActivity");
            String processInstanceId = processInstance.getId();
            Task caseTask = processEngineTaskService.createTaskQuery().processInstanceIdWithChildren(processInstance.getId()).singleResult();

            ProcessInstance subProcessInstance = processEngineRuntimeService.createProcessInstanceQuery()
                    .superProcessInstanceId(processInstanceId)
                    .singleResult();
            String subProcessInstanceId = subProcessInstance.getId();

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseTask.getScopeId()).singleResult();
            String caseInstanceId = caseInstance.getId();

            List<EntityLink> entityLinks = processEngineRuntimeService.getEntityLinkChildrenForProcessInstance(processInstanceId);

            assertThat(entityLinks)
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, subProcessInstanceId, ScopeTypes.BPMN, EntityLinkType.CHILD),
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseInstanceId, ScopeTypes.CMMN, EntityLinkType.CHILD),
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(entityLinks)
                    .extracting(EntityLink::getRootScopeId, EntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );
            
            entityLinks = processEngineRuntimeService.getEntityLinkChildrenForProcessInstance(subProcessInstanceId);

            assertThat(entityLinks)
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.PARENT, caseInstanceId, ScopeTypes.CMMN, EntityLinkType.CHILD),
                            tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.GRAND_PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(entityLinks)
                    .extracting(EntityLink::getRootScopeId, EntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );
            
            entityLinks = cmmnRuntimeService.getEntityLinkChildrenForCaseInstance(caseInstanceId);

            assertThat(entityLinks)
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(caseInstanceId, ScopeTypes.CMMN, HierarchyType.PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(entityLinks)
                    .extracting(EntityLink::getRootScopeId, EntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );

            entityLinks = processEngineRuntimeService.getEntityLinkParentsForTask(caseTask.getId());

            assertThat(entityLinks)
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD),
                            tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.GRAND_PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD),
                            tuple(caseInstanceId, ScopeTypes.CMMN, HierarchyType.PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(entityLinks)
                    .extracting(EntityLink::getRootScopeId, EntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );

            List<Tuple> sameRootEntityLinks = Arrays.asList(
                    tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, subProcessInstanceId, ScopeTypes.BPMN, EntityLinkType.CHILD),
                    tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseInstanceId, ScopeTypes.CMMN, EntityLinkType.CHILD),
                    tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD),

                    tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.PARENT, caseInstanceId, ScopeTypes.CMMN, EntityLinkType.CHILD),
                    tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.GRAND_PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD),

                    tuple(caseInstanceId, ScopeTypes.CMMN, HierarchyType.PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
            );

            assertThat(processEngineRuntimeService.getEntityLinkChildrenWithSameRootAsProcessInstance(processInstanceId))
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrderElementsOf(sameRootEntityLinks);

            assertThat(processEngineRuntimeService.getEntityLinkChildrenWithSameRootAsProcessInstance(subProcessInstanceId))
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrderElementsOf(sameRootEntityLinks);

            assertThat(cmmnRuntimeService.getEntityLinkChildrenWithSameRootAsCaseInstance(caseInstanceId))
                    .extracting(EntityLink::getScopeId, EntityLink::getScopeType, EntityLink::getHierarchyType, EntityLink::getReferenceScopeId,
                            EntityLink::getReferenceScopeType, EntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrderElementsOf(sameRootEntityLinks);

            cmmnTaskService.complete(caseTask.getId());

            assertCaseInstanceEnded(caseInstance);

            List<HistoricEntityLink> historicEntityLinks = processEngineHistoryService.getHistoricEntityLinkChildrenForProcessInstance(processInstanceId);

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, subProcessInstanceId, ScopeTypes.BPMN, EntityLinkType.CHILD),
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseInstanceId, ScopeTypes.CMMN, EntityLinkType.CHILD),
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getRootScopeId, HistoricEntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );


            historicEntityLinks = processEngineHistoryService.getHistoricEntityLinkChildrenForProcessInstance(subProcessInstanceId);

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.PARENT, caseInstanceId, ScopeTypes.CMMN, EntityLinkType.CHILD),
                            tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.GRAND_PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getRootScopeId, HistoricEntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );

            historicEntityLinks = cmmnHistoryService.getHistoricEntityLinkChildrenForCaseInstance(caseInstanceId);

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(caseInstanceId, ScopeTypes.CMMN, HierarchyType.PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getRootScopeId, HistoricEntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );

            historicEntityLinks = processEngineHistoryService.getHistoricEntityLinkParentsForTask(caseTask.getId());

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrder(
                            tuple(processInstanceId, ScopeTypes.BPMN, HierarchyType.ROOT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD),
                            tuple(subProcessInstanceId, ScopeTypes.BPMN, HierarchyType.GRAND_PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD),
                            tuple(caseInstanceId, ScopeTypes.CMMN, HierarchyType.PARENT, caseTask.getId(), ScopeTypes.TASK, EntityLinkType.CHILD)
                    );

            assertThat(historicEntityLinks)
                    .extracting(HistoricEntityLink::getRootScopeId, HistoricEntityLink::getRootScopeType)
                    .containsOnly(
                            tuple(processInstanceId, ScopeTypes.BPMN)
                    );

            assertThat(processEngineHistoryService.getHistoricEntityLinkChildrenWithSameRootAsProcessInstance(processInstanceId))
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrderElementsOf(sameRootEntityLinks);

            assertThat(processEngineHistoryService.getHistoricEntityLinkChildrenWithSameRootAsProcessInstance(subProcessInstanceId))
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrderElementsOf(sameRootEntityLinks);

            assertThat(cmmnHistoryService.getHistoricEntityLinkChildrenWithSameRootAsCaseInstance(caseInstanceId))
                    .extracting(HistoricEntityLink::getScopeId, HistoricEntityLink::getScopeType, HistoricEntityLink::getHierarchyType, HistoricEntityLink::getReferenceScopeId,
                            HistoricEntityLink::getReferenceScopeType, HistoricEntityLink::getLinkType)
                    .as("scopeId, scopeType, hierarchyType, referenceScopeId, referenceScopeType, linkType")
                    .containsExactlyInAnyOrderElementsOf(sameRootEntityLinks);

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
    public void testCaseTaskWithCaseDefinitionKeyExpression() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithCaseDefinitionKeyExpression.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .variable("caseKeyVar", "oneHumanTaskCase")
                    .start();
            List<Task> processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngineTaskService.complete(processTasks.get(0).getId());

            String caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "myCaseInstanceId", String.class);

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();

            assertThat(caseInstance).isNotNull();

            List<Task> caseTasks = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).list();
            assertThat(caseTasks).hasSize(1);

            cmmnTaskService.complete(caseTasks.get(0).getId());

            CaseInstance dbCaseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).singleResult();
            assertThat(dbCaseInstance).isNull();

            processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngine.getTaskService().complete(processTasks.get(0).getId());
            assertThat(processEngineRuntimeService.createProcessInstanceQuery().count()).isZero();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    public void testCaseTaskWithSameDeployment() {
        Set<String> deploymentsToDelete = new HashSet<>();
        Deployment deploymentV1 = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithSameDeployment.bpmn20.xml")
                .addClasspathResource("org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
                .deploy();

        deploymentsToDelete.add(deploymentV1.getId());

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .start();

            String caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "caseInstanceId", String.class);

            Task task = processEngineTaskService.createTaskQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getName()).isEqualTo("The Task");

            // Starting after V2 deployment should use the same deployment task
            Deployment deploymentV2 = processEngineRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/oneHumanTaskCaseV2.cmmn")
                    .deploy();

            deploymentsToDelete.add(deploymentV2.getId());

            processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .start();

            caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "caseInstanceId", String.class);

            task = processEngineTaskService.createTaskQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getName()).isEqualTo("The Task");

        } finally {
            for (String deploymentId : deploymentsToDelete) {
                cmmnRepositoryService.createDeploymentQuery()
                        .parentDeploymentId(deploymentId)
                        .list()
                        .forEach(deployment -> cmmnRepositoryService.deleteDeployment(deployment.getId(), true));
                processEngineRepositoryService.deleteDeployment(deploymentId, true);
            }
        }
    }

    @Test
    public void testCaseTaskWithSameDeploymentInTenant() {
        Set<String> deploymentsToDelete = new HashSet<>();
        Deployment deploymentV1 = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithSameDeployment.bpmn20.xml")
                .addClasspathResource("org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
                .tenantId("flowable")
                .deploy();

        deploymentsToDelete.add(deploymentV1.getId());

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .tenantId("flowable")
                    .start();

            String caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "caseInstanceId", String.class);

            Task task = processEngineTaskService.createTaskQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task)
                    .extracting(Task::getName, Task::getTenantId)
                    .containsExactly("The Task", "flowable");

            // Starting after V2 deployment should use the same deployment task
            Deployment deploymentV2 = processEngineRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/oneHumanTaskCaseV2.cmmn")
                    .tenantId("flowable")
                    .deploy();

            deploymentsToDelete.add(deploymentV2.getId());

            processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .tenantId("flowable")
                    .start();

            caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "caseInstanceId", String.class);

            task = processEngineTaskService.createTaskQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task)
                    .extracting(Task::getName, Task::getTenantId)
                    .containsExactly("The Task", "flowable");

        } finally {
            for (String deploymentId : deploymentsToDelete) {
                cmmnRepositoryService.createDeploymentQuery()
                        .parentDeploymentId(deploymentId)
                        .list()
                        .forEach(deployment -> cmmnRepositoryService.deleteDeployment(deployment.getId(), true));
                processEngineRepositoryService.deleteDeployment(deploymentId, true);
            }
        }
    }

    @Test
    public void testCaseTaskWithSameDeploymentFalse() {
        Set<String> deploymentsToDelete = new HashSet<>();
        Deployment deploymentV1 = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithSameDeploymentFalse.bpmn20.xml")
                .addClasspathResource("org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
                .deploy();

        deploymentsToDelete.add(deploymentV1.getId());

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .start();

            String caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "caseInstanceId", String.class);

            Task task = processEngineTaskService.createTaskQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getName()).isEqualTo("The Task");

            // Starting after V2 deployment should use the same deployment task
            Deployment deploymentV2 = processEngineRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/oneHumanTaskCaseV2.cmmn")
                    .deploy();

            deploymentsToDelete.add(deploymentV2.getId());

            processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .start();

            caseInstanceId = processEngineRuntimeService.getVariable(processInstance.getId(), "caseInstanceId", String.class);

            task = processEngineTaskService.createTaskQuery()
                    .caseInstanceId(caseInstanceId)
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getName()).isEqualTo("The Task V2");

        } finally {
            for (String deploymentId : deploymentsToDelete) {
                cmmnRepositoryService.createDeploymentQuery()
                        .parentDeploymentId(deploymentId)
                        .list()
                        .forEach(deployment -> cmmnRepositoryService.deleteDeployment(deployment.getId(), true));
                processEngineRepositoryService.deleteDeployment(deploymentId, true);
            }
        }
    }

    @Test
    @CmmnDeployment
    public void testCaseTaskWithParameters() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithParameters.bpmn20.xml")
                .deploy();

        try {
            Map<String, Object> variables = new HashMap<>();
            variables.put("testVar", "test");
            variables.put("testNumVar", 43);
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTask", variables);
            List<Task> processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngineTaskService.complete(processTasks.get(0).getId());

            Execution execution = processEngineRuntimeService.createExecutionQuery().onlyChildExecutions()
                    .processInstanceId(processInstance.getId())
                    .singleResult();

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceCallbackId(execution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();

            assertThat(caseInstance).isNotNull();

            assertThat(cmmnRuntimeService.getVariable(caseInstance.getId(), "caseTestVar")).isEqualTo("test");
            assertThat(cmmnRuntimeService.getVariable(caseInstance.getId(), "caseTestNumVar")).isEqualTo(43);

            List<Task> caseTasks = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).list();
            assertThat(caseTasks).hasSize(1);

            cmmnRuntimeService.setVariable(caseInstance.getId(), "caseResult", "someResult");

            cmmnTaskService.complete(caseTasks.get(0).getId());

            CaseInstance dbCaseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).singleResult();
            assertThat(dbCaseInstance).isNull();

            processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "processResult")).isEqualTo("someResult");

            processEngine.getTaskService().complete(processTasks.get(0).getId());
            assertThat(processEngineRuntimeService.createProcessInstanceQuery().count()).isZero();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment
    public void testProcessWithUserTaskAndCaseTaskIOParameters() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/processWithUserTaskAndCaseTask.bpmn20.xml")
                .deploy();

        try {
            String inVar1Content = "First input value";
            String inVar2Content = "Second input value";
            String outVarContent = "Result from sub case";

            // Start the parent process with 2 input variables
            Map<String, Object> variables = new HashMap<>();
            variables.put("parentVar1", inVar1Content);
            variables.put("parentVar2", inVar2Content);
            ProcessInstance parentProcessInstance = processEngineRuntimeService.startProcessInstanceByKey(
                    "parentProcessWithUserTaskAndCaseTask", variables);

            // Both the parent user task and the child case task should be active
            Task parentTask = processEngineTaskService.createTaskQuery()
                    .processInstanceId(parentProcessInstance.getId())
                    .singleResult();
            assertThat(parentTask).isNotNull();
            assertThat(parentTask.getName()).isEqualTo("Parent User Task");

            // Verify the child case was started
            Execution caseTaskExecution = processEngineRuntimeService.createExecutionQuery()
                    .onlyChildExecutions()
                    .processInstanceId(parentProcessInstance.getId())
                    .activityId("caseServiceTask")
                    .singleResult();
            assertThat(caseTaskExecution).isNotNull();

            CaseInstance childCaseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .caseInstanceCallbackId(caseTaskExecution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();
            assertThat(childCaseInstance).isNotNull();

            // Verify the child case received both input variables
            assertThat(cmmnRuntimeService.getVariable(childCaseInstance.getId(), "childVar1")).isEqualTo(inVar1Content);
            assertThat(cmmnRuntimeService.getVariable(childCaseInstance.getId(), "childVar2")).isEqualTo(inVar2Content);

            // Set a variable on the child case and complete the child human task
            Task childTask = cmmnTaskService.createTaskQuery()
                    .caseInstanceId(childCaseInstance.getId())
                    .singleResult();
            assertThat(childTask).isNotNull();
            assertThat(childTask.getName()).isEqualTo("Child Task");
            cmmnRuntimeService.setVariable(childCaseInstance.getId(), "childResult", outVarContent);
            cmmnTaskService.complete(childTask.getId());

            // Verify the child case has ended
            assertThat(cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(childCaseInstance.getId()).singleResult()).isNull();

            // Verify the out parameter variable is now available on the parent process
            assertThat(processEngineRuntimeService.getVariable(parentProcessInstance.getId(), "parentResult")).isEqualTo(outVarContent);

            // Complete the parent user task
            processEngineTaskService.complete(parentTask.getId());

            // Verify the parent process has ended
            assertThat(processEngineRuntimeService.createProcessInstanceQuery()
                    .processInstanceId(parentProcessInstance.getId()).count()).isZero();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/CaseTaskTest.testCaseTaskWithParameters.cmmn")
    public void testCaseTaskWithCaseNameAndBusinessKey() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithCaseNameAndBusinessKey.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .variable("caseName", "Test")
                    .variable("caseBusinessKey", "case-test-business")
                    .start();
            List<Task> processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngineTaskService.complete(processTasks.get(0).getId());

            Execution execution = processEngineRuntimeService.createExecutionQuery().onlyChildExecutions()
                    .processInstanceId(processInstance.getId())
                    .singleResult();

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceCallbackId(execution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();

            assertThat(caseInstance).isNotNull();
            assertThat(caseInstance)
                    .extracting(CaseInstance::getName, CaseInstance::getBusinessKey)
                    .containsExactly("Custom Test Name", "case-test-business");
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn")
    public void testDeleteCaseTaskShouldNotBePossible() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTask");
            List<Task> processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngineTaskService.complete(processTasks.get(0).getId());

            Execution execution = processEngineRuntimeService.createExecutionQuery().onlyChildExecutions()
                    .processInstanceId(processInstance.getId())
                    .singleResult();

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceCallbackId(execution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();

            assertThat(caseInstance).isNotNull();

            List<Task> caseTasks = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).list();
            assertThat(caseTasks).hasSize(1);

            assertThatThrownBy(() -> processEngineTaskService.deleteTask(caseTasks.get(0).getId()))
                    .isExactlyInstanceOf(FlowableIllegalStateException.class)
                    .hasMessageContaining("The Task[id=" + caseTasks.get(0).getId() + ", key=")
                    .hasMessageContaining("cannot be deleted")
                    .hasMessageContaining("running case");

            cmmnTaskService.complete(caseTasks.get(0).getId());

            CaseInstance dbCaseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).singleResult();
            assertThat(dbCaseInstance).isNull();

            processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngine.getTaskService().complete(processTasks.get(0).getId());
            assertThat(processEngineRuntimeService.createProcessInstanceQuery().count()).isZero();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/oneProcessTask.cmmn", "org/flowable/cmmn/test/oneServiceTask.cmmn" })
    public void testCaseHierarchyResolvement() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/oneCaseTaskProcess.bpmn20.xml")
                .deploy();

        try {
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("oneProcessTaskCase").start();
            assertThat(cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).count()).isZero();
            HistoricVariableInstance variableInstance = cmmnHistoryService.createHistoricVariableInstanceQuery()
                    .variableName("linkCount")
                    .singleResult();
            assertThat(variableInstance.getValue()).isEqualTo(2);

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/oneProcessTask.cmmn", "org/flowable/cmmn/test/oneServiceTask.cmmn" })
    public void testCaseHierarchyResolvementWithUserTask() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/userTaskAndCaseTaskProcess.bpmn20.xml")
                .deploy();

        try {
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("oneProcessTaskCase").start();
            Task task = processEngineTaskService.createTaskQuery().taskDefinitionKey("userTask").singleResult();
            processEngineTaskService.complete(task.getId());

            assertThat(cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).count()).isZero();
            HistoricVariableInstance variableInstance = cmmnHistoryService.createHistoricVariableInstanceQuery()
                    .variableName("linkCount")
                    .singleResult();
            assertThat(variableInstance.getValue()).isEqualTo(2);

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskIdVariableName() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTask");
            processEngineTaskService.complete(processEngineTaskService.createTaskQuery().singleResult().getId());
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();
            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "myCaseInstanceId")).isEqualTo(caseInstance.getId());

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskIdVariableNameExpression() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithIdNameExpressions.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .variable("counter", 1)
                    .start();
            processEngineTaskService.complete(processEngineTaskService.createTaskQuery().singleResult().getId());
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();
            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "myVariable-1")).isEqualTo(caseInstance.getId());

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskWithTerminateEndEvent() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTerminateEndEventOnDifferentExecution.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateByEndEvent");
            Task task = processEngineTaskService.createTaskQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getTaskDefinitionKey()).isEqualTo("formTask1");

            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery().count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(1);

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNotNull();
            assertThat(caseTask1Execution.getReferenceType()).isEqualTo(ReferenceTypes.EXECUTION_CHILD_CASE);

            // Act
            processEngineTaskService.complete(task.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskWithTwoCaseTasksWithTerminateEndEvent() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTwoParallelCasesAndWithTerminateEndEventOnDifferentExecution.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateByEndEvent");
            Task task = processEngineTaskService.createTaskQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getTaskDefinitionKey()).isEqualTo("formTask1");

            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(2);

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNotNull();
            assertThat(caseTask1Execution.getReferenceType()).isEqualTo(ReferenceTypes.EXECUTION_CHILD_CASE);

            // Act
            processEngineTaskService.complete(task.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskWithTwoCaseTasksWithTerminateEndEventWithoutReference() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTwoParallelCasesAndWithTerminateEndEventOnDifferentExecution.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateByEndEvent");
            Task task = processEngineTaskService.createTaskQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .singleResult();
            assertThat(task).isNotNull();
            assertThat(task.getTaskDefinitionKey()).isEqualTo("formTask1");

            processEngineManagementService.executeCommand(new ClearExecutionReferenceCmd());

            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(2);

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNull();
            assertThat(caseTask1Execution.getReferenceType()).isNull();
            // Act
            processEngineTaskService.complete(task.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskWithTerminatingSignalBoundaryEvent() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTerminatingSignalBoundaryEvent.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateBySignalTestCase");
            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(1);

            Execution myExternalSignalExecution = processEngineRuntimeService.createExecutionQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .signalEventSubscriptionName("myExternalSignal")
                    .singleResult();

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNotNull();
            assertThat(caseTask1Execution.getReferenceType()).isEqualTo(ReferenceTypes.EXECUTION_CHILD_CASE);

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();
            assertThat(caseInstance.getId()).isEqualTo(caseTask1Execution.getReferenceId());

            // Act
            processEngineRuntimeService.signalEventReceived("myExternalSignal", myExternalSignalExecution.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }

    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTaskWithTerminatingSignalBoundaryEventWithoutReference() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTerminatingSignalBoundaryEvent.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateBySignalTestCase");
            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(1);

            processEngineManagementService.executeCommand(new ClearExecutionReferenceCmd());

            Execution myExternalSignalExecution = processEngineRuntimeService.createExecutionQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .signalEventSubscriptionName("myExternalSignal")
                    .singleResult();

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNull();
            assertThat(caseTask1Execution.getReferenceType()).isNull();

            // Act
            processEngineRuntimeService.signalEventReceived("myExternalSignal", myExternalSignalExecution.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }

    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTasksInSubProcessWithTerminatingSignalBoundaryEvent() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTasksInSubProcessWithTerminatingSignalBoundaryEvent.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateTwoCasesWithinSubprocessBySignalEvent");
            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(2);

            Execution myExternalSignalExecution = processEngineRuntimeService.createExecutionQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .signalEventSubscriptionName("myExternalSignal")
                    .singleResult();

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNotNull();
            assertThat(caseTask1Execution.getReferenceType()).isEqualTo(ReferenceTypes.EXECUTION_CHILD_CASE);

            // Act
            processEngineRuntimeService.signalEventReceived("myExternalSignal", myExternalSignalExecution.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }

    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTasksInSubProcessWithTerminatingSignalBoundaryEventWithoutReference() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTasksInSubProcessWithTerminatingSignalBoundaryEvent.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateTwoCasesWithinSubprocessBySignalEvent");
            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(2);

            processEngineManagementService.executeCommand(new ClearExecutionReferenceCmd());

            Execution myExternalSignalExecution = processEngineRuntimeService.createExecutionQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .signalEventSubscriptionName("myExternalSignal")
                    .singleResult();

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNull();
            assertThat(caseTask1Execution.getReferenceType()).isNull();

            // Act
            processEngineRuntimeService.signalEventReceived("myExternalSignal", myExternalSignalExecution.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isZero();
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }

    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTasksWithTerminatingSignalBoundaryEventOnOnlyOneOfTwoCaseTask() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTerminatingSignalBoundaryEventOnOnlyOneOfTwoCaseTask.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateOneOfTwoCasesBySignalTestCase");
            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(2);

            Execution myExternalSignalExecution = processEngineRuntimeService.createExecutionQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .signalEventSubscriptionName("myExternalSignal")
                    .singleResult();

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNotNull();
            assertThat(caseTask1Execution.getReferenceType()).isEqualTo(ReferenceTypes.EXECUTION_CHILD_CASE);

            // Act
            processEngineRuntimeService.signalEventReceived("myExternalSignal", myExternalSignalExecution.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isEqualTo(1);
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .singleResult();
            cmmnRuntimeService.terminateCaseInstance(caseInstance.getId());
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }

    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCaseTasksWithTerminatingSignalBoundaryEventOnOnlyOneOfTwoCaseTaskWithoutReference() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcessWithTerminatingSignalBoundaryEventOnOnlyOneOfTwoCaseTask.bpmn20.xml")
                .deploy();

        try {
            // Arrange
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("terminateOneOfTwoCasesBySignalTestCase");
            long numberOfActiveCaseInstances = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstances).isEqualTo(2);

            processEngineManagementService.executeCommand(new ClearExecutionReferenceCmd());

            Execution myExternalSignalExecution = processEngineRuntimeService.createExecutionQuery()
                    .processInstanceId(processInstance.getProcessInstanceId())
                    .signalEventSubscriptionName("myExternalSignal")
                    .singleResult();

            Execution caseTask1Execution = processEngineRuntimeService.createExecutionQuery().activityId("caseTask1").singleResult();
            assertThat(caseTask1Execution.getReferenceId()).isNull();
            assertThat(caseTask1Execution.getReferenceType()).isNull();

            // Act
            processEngineRuntimeService.signalEventReceived("myExternalSignal", myExternalSignalExecution.getId());

            // Assert
            long numberOfActiveCaseInstancesAfterCompletion = cmmnRuntimeService.createCaseInstanceQuery()
                    .count();
            assertThat(numberOfActiveCaseInstancesAfterCompletion).isEqualTo(1);
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .singleResult();
            cmmnRuntimeService.terminateCaseInstance(caseInstance.getId());
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }

    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testCompleteCaseTaskWithSuspendedParentProcessInstance() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
            .addClasspathResource("org/flowable/cmmn/test/caseTaskProcess.bpmn20.xml")
            .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTask");
            processEngineTaskService.complete(processEngineTaskService.createTaskQuery().singleResult().getId());
            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();

            processEngineRuntimeService.suspendProcessInstanceById(processInstance.getId());

            Task taskInCaseInstance = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();

            assertThatThrownBy(() -> cmmnTaskService.complete(taskInCaseInstance.getId()))
                    .isInstanceOf(FlowableConflictException.class)
                    .hasMessageContaining("Cannot complete case task. Parent process instance")
                    .hasMessageContaining("is suspended");

            processEngineRuntimeService.activateProcessInstanceById(processInstance.getId());
            cmmnTaskService.complete(taskInCaseInstance.getId());
            assertCaseInstanceEnded(caseInstance);

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testSequentialMultiInstanceCaseTask() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskSequentialMultiInstanceProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .variable("nrOfLoops", 3)
                    .start();

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();
            Task task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
            Map<String, Object> variables = new HashMap<>();
            variables.put("approved", false);
            variables.put("description", "description task 0");
            cmmnTaskService.complete(task.getId(), variables);

            caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();
            task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
            variables = new HashMap<>();
            variables.put("approved", true);
            variables.put("description", "description task 1");
            cmmnTaskService.complete(task.getId(), variables);

            caseInstance = cmmnRuntimeService.createCaseInstanceQuery().singleResult();
            task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
            variables = new HashMap<>();
            variables.put("approved", false);
            variables.put("description", "description task 2");
            cmmnTaskService.complete(task.getId(), variables);

            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "approved")).isNull();
            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "description")).isNull();

            VariableInstance reviews = processEngineRuntimeService.getVariableInstance(processInstance.getId(), "reviews");

            assertThat(reviews).isNotNull();
            assertThat(reviews.getTypeName()).isEqualTo(JsonType.TYPE_NAME);
            assertThatJson(reviews.getValue())
                    .isEqualTo("["
                            + "{ approved: false, description: 'description task 0' },"
                            + "{ approved: true, description: 'description task 1' },"
                            + "{ approved: false, description: 'description task 2' }"
                            + "]");

            if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, (ProcessEngineConfigurationImpl) processEngineConfiguration)) {
                HistoricVariableInstance historicReviews = processEngineHistoryService.createHistoricVariableInstanceQuery()
                        .variableName("reviews")
                        .singleResult();
                assertThat(historicReviews).isNotNull();
                assertThat(historicReviews.getVariableTypeName()).isEqualTo(JsonType.TYPE_NAME);
                assertThatJson(historicReviews.getValue())
                        .isEqualTo("["
                                + "{ approved: false, description: 'description task 0' },"
                                + "{ approved: true, description: 'description task 1' },"
                                + "{ approved: false, description: 'description task 2' }"
                                + "]");
            }

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = { "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn" })
    public void testParallelMultiInstanceCaseTask() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskParallelMultiInstanceProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("caseTask")
                    .variable("nrOfLoops", 3)
                    .start();

            List<CaseInstance> caseInstances = cmmnRuntimeService.createCaseInstanceQuery().list();
            CaseInstance caseInstance = caseInstances.get(0);
            Task task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
            Map<String, Object> variables = new HashMap<>();
            variables.put("approved", false);
            variables.put("description", "description task 0");
            cmmnTaskService.complete(task.getId(), variables);

            caseInstance = caseInstances.get(1);
            task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
            variables = new HashMap<>();
            variables.put("approved", true);
            variables.put("description", "description task 1");
            cmmnTaskService.complete(task.getId(), variables);

            caseInstance = caseInstances.get(2);
            task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
            variables = new HashMap<>();
            variables.put("approved", false);
            variables.put("description", "description task 2");
            cmmnTaskService.complete(task.getId(), variables);

            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "approved")).isNull();
            assertThat(processEngineRuntimeService.getVariable(processInstance.getId(), "description")).isNull();

            VariableInstance reviews = processEngineRuntimeService.getVariableInstance(processInstance.getId(), "reviews");

            assertThat(reviews).isNotNull();
            assertThat(reviews.getTypeName()).isEqualTo(JsonType.TYPE_NAME);
            assertThatJson(reviews.getValue())
                    .when(Option.IGNORING_ARRAY_ORDER)
                    .isEqualTo("["
                            + "{ approved: false, description: 'description task 0' },"
                            + "{ approved: true, description: 'description task 1' },"
                            + "{ approved: false, description: 'description task 2' }"
                            + "]");

            if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.AUDIT, (ProcessEngineConfigurationImpl) processEngineConfiguration)) {
                HistoricVariableInstance historicReviews = processEngineHistoryService.createHistoricVariableInstanceQuery()
                        .variableName("reviews")
                        .singleResult();
                assertThat(historicReviews).isNotNull();
                assertThat(historicReviews.getVariableTypeName()).isEqualTo(JsonType.TYPE_NAME);
                assertThatJson(historicReviews.getValue())
                        .when(Option.IGNORING_ARRAY_ORDER)
                        .isEqualTo("["
                                + "{ approved: false, description: 'description task 0' },"
                                + "{ approved: true, description: 'description task 1' },"
                                + "{ approved: false, description: 'description task 2' }"
                                + "]");
            }

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
    public void testGetCaseInstanceByRootScopeId() {

        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/nestedCallActivityProcess.bpmn20.xml")
                .addClasspathResource("org/flowable/cmmn/test/oneCaseTaskProcessV2.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("nestedCallActivity");

            ActivityInstance callActivity = processEngineRuntimeService.createActivityInstanceQuery().activityId("theTask")
                    .processInstanceId(processInstance.getId())
                    .singleResult();

            ActivityInstance caseTaskActivity = processEngineRuntimeService.createActivityInstanceQuery().activityId("theTask")
                    .processInstanceId(callActivity.getCalledProcessInstanceId())
                    .singleResult();

            String caseInstanceId = processEngineRuntimeService.createExecutionQuery().executionId(caseTaskActivity.getExecutionId()).singleResult()
                    .getReferenceId();

            CaseInstance loadedCaseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceRootScopeId(processInstance.getId())
                    .singleResult();

            assertThat(caseInstanceId).isEqualTo(loadedCaseInstance.getId());
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/oneHumanTaskCase.cmmn")
    public void testGetCaseInstanceByParentScopeId() {
        Collection<String> deploymentsToDelete = new HashSet<>();

        deploymentsToDelete.add(processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/nestedCallActivityProcess.bpmn20.xml")
                .addClasspathResource("org/flowable/cmmn/test/oneCaseTaskProcessV2.bpmn20.xml")
                .deploy()
                .getId());

        try {
            deploymentsToDelete.add(processEngineRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/nestedCallActivityProcess.bpmn20.xml")
                    .deploy()
                    .getId());

            deploymentsToDelete.add(processEngineRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/oneCaseTaskProcessV2.bpmn20.xml")
                    .deploy()
                    .getId());

            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("nestedCallActivity");

            ActivityInstance callActivity = processEngineRuntimeService.createActivityInstanceQuery().activityId("theTask")
                    .processInstanceId(processInstance.getId())
                    .singleResult();

            ActivityInstance caseTaskActivity = processEngineRuntimeService.createActivityInstanceQuery().activityId("theTask")
                    .processInstanceId(callActivity.getCalledProcessInstanceId())
                    .singleResult();

            String caseInstanceId = processEngineRuntimeService.createExecutionQuery().executionId(caseTaskActivity.getExecutionId()).singleResult()
                    .getReferenceId();

            CaseInstance loadedCaseInstance = cmmnRuntimeService.createCaseInstanceQuery().caseInstanceParentScopeId(callActivity.getCalledProcessInstanceId())
                    .singleResult();

            assertThat(caseInstanceId).isEqualTo(loadedCaseInstance.getId());
        } finally {
            for (String deploymentId : deploymentsToDelete) {
                cmmnRepositoryService.createDeploymentQuery()
                        .parentDeploymentId(deploymentId)
                        .list()
                        .forEach(deployment -> cmmnRepositoryService.deleteDeployment(deployment.getId(), true));
                processEngineRepositoryService.deleteDeployment(deploymentId, true);
            }
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/CaseTaskTest.childCaseWithAsyncFirstStep.cmmn")
    public void testCaseTaskInMappingWithArrayNodeAsyncFirstPlanItem() {

        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/CaseTaskTest.testCaseTaskMappingMappingWithArrayNode.bpmn20.xml")
                .deploy();

        try {

            ObjectMapper objectMapper = processEngineConfiguration.getObjectMapper();
            ArrayNode arrayNode = objectMapper.createArrayNode();
            for (int i = 0; i < 10; i++) {
                ObjectNode arrayElement = objectMapper.createObjectNode();
                arrayElement.put("field", "value-" + i);
                arrayNode.add(arrayElement);
            }

            Map<String, Object> variables = new HashMap<>();
            variables.put("myRootVariable", arrayNode);
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTaskMapping", variables);

            List<CaseInstance> caseInstances = cmmnRuntimeService.createCaseInstanceQuery().list();
            assertThat(caseInstances).hasSize(10);

            // The script task is async, so the change will only have happened after the job is executed
            for (CaseInstance caseInstance : caseInstances) {
                JsonNode jsonNode = (JsonNode) cmmnRuntimeService.getVariable(caseInstance.getId(), "myInMappedVariable");
                assertThat(jsonNode.path("field").asString()).startsWith("value-");
            }

            for (Job job : cmmnManagementService.createJobQuery().list()) {
                cmmnManagementService.executeJob(job.getId());
            }

            for (CaseInstance caseInstance : caseInstances) {
                JsonNode jsonNode = (JsonNode) cmmnRuntimeService.getVariable(caseInstance.getId(), "myInMappedVariable");
                assertThat(jsonNode.path("field").asString()).startsWith("CHANGED");
            }

            ArrayNode rootArrayNode = (ArrayNode) processEngineRuntimeService.getVariable(processInstance.getId(), "myRootVariable");
            assertThat(rootArrayNode).hasSize(10);
            for (JsonNode rootArrayNodeElement : rootArrayNode) {
                assertThat(rootArrayNodeElement.path("field").asString()).startsWith("value-");
            }

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/CaseTaskTest.childCaseWithSyncFirstStep.cmmn")
    public void testCaseTaskInMappingWithArrayNodeSyncFirstPlanItem() {

        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/CaseTaskTest.testCaseTaskMappingMappingWithArrayNode.bpmn20.xml")
                .deploy();

        try {

            ObjectMapper objectMapper = processEngineConfiguration.getObjectMapper();
            ArrayNode arrayNode = objectMapper.createArrayNode();
            for (int i = 0; i < 10; i++) {
                ObjectNode arrayElement = objectMapper.createObjectNode();
                arrayElement.put("field", "value-" + i);
                arrayNode.add(arrayElement);
            }

            Map<String, Object> variables = new HashMap<>();
            variables.put("myRootVariable", arrayNode);
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTaskMapping", variables);

            List<CaseInstance> caseInstances = cmmnRuntimeService.createCaseInstanceQuery().list();
            assertThat(caseInstances).hasSize(10);

            for (CaseInstance caseInstance : caseInstances) {
                JsonNode jsonNode = (JsonNode) cmmnRuntimeService.getVariable(caseInstance.getId(), "myInMappedVariable");
                assertThat(jsonNode.path("field").asString()).startsWith("CHANGED");
            }

            ArrayNode rootArrayNode = (ArrayNode) processEngineRuntimeService.getVariable(processInstance.getId(), "myRootVariable");
            assertThat(rootArrayNode).hasSize(10);
            for (JsonNode rootArrayNodeElement : rootArrayNode) {
                assertThat(rootArrayNodeElement.path("field").asString()).startsWith("value-");
            }

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    static class ClearExecutionReferenceCmd implements Command<Void> {

        @Override
        public Void execute(CommandContext commandContext) {
            ProcessEngineConfigurationImpl processEngineConfiguration = CommandContextUtil.getProcessEngineConfiguration(commandContext);
            List<Execution> query = new ExecutionQueryImpl(processEngineConfiguration.getCommandExecutor(), processEngineConfiguration).list();
            ExecutionEntityManager entityManager = CommandContextUtil.getExecutionEntityManager(commandContext);
            for (Execution execution : query) {
                ExecutionEntity executionEntity = (ExecutionEntity) execution;
                executionEntity.setReferenceId(null);
                executionEntity.setReferenceType(null);
                entityManager.update(executionEntity);
            }

            return null;
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn")
    public void testParentProcessInstanceIdQuery() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey("caseTask");
            List<Task> processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);

            processEngineTaskService.complete(processTasks.get(0).getId());

            CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .parentProcessInstanceId(processInstance.getId())
                    .singleResult();
            assertThat(caseInstance).isNotNull();
            assertThat(caseInstance.getCallbackType()).isEqualTo(CallbackTypes.EXECUTION_CHILD_CASE);

            assertThat(cmmnRuntimeService.createCaseInstanceQuery()
                    .parentProcessInstanceId("nonExistingId")
                    .count()).isZero();

            HistoricCaseInstance historicCaseInstance = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .parentProcessInstanceId(processInstance.getId())
                    .singleResult();
            assertThat(historicCaseInstance).isNotNull();
            assertThat(historicCaseInstance.getId()).isEqualTo(caseInstance.getId());

            assertThat(cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .parentProcessInstanceId("nonExistingId")
                    .count()).isZero();

            List<Task> caseTasks = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).list();
            assertThat(caseTasks).hasSize(1);
            cmmnTaskService.complete(caseTasks.get(0).getId());

            assertThat(cmmnRuntimeService.createCaseInstanceQuery()
                    .parentProcessInstanceId(processInstance.getId())
                    .count()).isZero();

            assertThat(cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .parentProcessInstanceId(processInstance.getId())
                    .singleResult()).isNotNull();

            processTasks = processEngineTaskService.createTaskQuery().processInstanceId(processInstance.getId()).list();
            assertThat(processTasks).hasSize(1);
            processEngineTaskService.complete(processTasks.get(0).getId());

            assertThat(cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .parentProcessInstanceId(processInstance.getId())
                    .singleResult()).isNotNull();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment
    public void testCaseTaskInheritVariables() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskInheritVariablesProcess.bpmn20.xml")
                .deploy();

        try {
            ObjectNode jsonVariable = processEngineConfiguration.getObjectMapper().createObjectNode();
            jsonVariable.put("field", "value");

            Map<String, Object> variables = new HashMap<>();
            variables.put("parentVar1", "hello");
            variables.put("parentVar2", "world");
            variables.put("parentVarJson", jsonVariable);
            ProcessInstance processInstance = processEngineRuntimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("inheritVariablesProcess")
                    .variables(variables)
                    .transientVariables(Collections.singletonMap("parentTransientVar", "temp"))
                    .start();

            Execution caseTaskExecution = processEngineRuntimeService.createExecutionQuery()
                    .onlyChildExecutions()
                    .processInstanceId(processInstance.getId())
                    .activityId("caseServiceTask")
                    .singleResult();
            assertThat(caseTaskExecution).isNotNull();

            CaseInstance childCaseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .caseInstanceCallbackId(caseTaskExecution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();
            assertThat(childCaseInstance).isNotNull();

            // All parent process variables are inherited into the child case instance (like a call activity)
            assertThat(cmmnRuntimeService.getVariable(childCaseInstance.getId(), "parentVar1")).isEqualTo("hello");

            // JSON variables are inherited (deep copied, consistent with in parameter handling)
            JsonNode childJson = (JsonNode) cmmnRuntimeService.getVariable(childCaseInstance.getId(), "parentVarJson");
            assertThat(childJson.path("field").asString()).isEqualTo("value");

            // An explicit in parameter takes precedence over the inherited variable
            assertThat(cmmnRuntimeService.getVariable(childCaseInstance.getId(), "parentVar2")).isEqualTo("overridden");

            // Transient variables are inherited as transient: available while the child starts (the child task
            // name resolves the ${parentTransientVar} expression) but not persisted on the child.
            assertThat(cmmnTaskService.createTaskQuery().caseInstanceId(childCaseInstance.getId()).singleResult().getName()).isEqualTo("temp");
            assertThat(cmmnRuntimeService.getVariable(childCaseInstance.getId(), "parentTransientVar")).isNull();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/caseTaskInheritVariablesDisabledChildCase.cmmn")
    public void testCaseTaskInheritVariablesDisabled() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskInheritVariablesDisabledProcess.bpmn20.xml")
                .deploy();

        try {
            ProcessInstance processInstance = processEngineRuntimeService.startProcessInstanceByKey(
                    "inheritVariablesDisabledProcess", Collections.<String, Object>singletonMap("parentVar1", "hello"));

            Execution caseTaskExecution = processEngineRuntimeService.createExecutionQuery()
                    .onlyChildExecutions()
                    .processInstanceId(processInstance.getId())
                    .activityId("caseServiceTask")
                    .singleResult();
            assertThat(caseTaskExecution).isNotNull();

            CaseInstance childCaseInstance = cmmnRuntimeService.createCaseInstanceQuery()
                    .caseInstanceCallbackId(caseTaskExecution.getId())
                    .caseInstanceCallbackType(CallbackTypes.EXECUTION_CHILD_CASE)
                    .singleResult();
            assertThat(childCaseInstance).isNotNull();

            // Without inheritVariables, parent variables are not copied into the child case
            assertThat(cmmnRuntimeService.getVariable(childCaseInstance.getId(), "parentVar1")).isNull();

        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/CaseTaskTest.testCaseTask.cmmn")
    public void testCompleteTaskWithWrongEngine() {
        processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/caseTaskProcess.bpmn20.xml")
                .deploy();
        processEngineRuntimeService.startProcessInstanceByKey("caseTask");
        String processTaskId = processEngineTaskService.createTaskQuery().singleResult().getId();

        assertThatThrownBy(() -> cmmnTaskService.complete(processTaskId))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Task[id=" + processTaskId + ", key=")
                .hasMessageEndingWith("] is created by the process engine and should be completed via the process engine API");
        assertThatThrownBy(() -> cmmnTaskService.completeTaskWithForm(processTaskId, "form", "outcome", Collections.emptyMap()))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Task[id=" + processTaskId + ", key=")
                .hasMessageEndingWith("] is created by the process engine and should be completed via the process engine API");

        processEngineTaskService.complete(processTaskId);
        String caseTaskId = cmmnTaskService.createTaskQuery().singleResult().getId();

        assertThatThrownBy(() -> processEngineTaskService.complete(caseTaskId))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("The Task[id=" + caseTaskId + ", key=")
                .hasMessageEndingWith("] is created by the cmmn engine and should be completed via the cmmn engine API");
        assertThatThrownBy(() -> processEngineTaskService.completeTaskWithForm(caseTaskId, "form", "outcome", Collections.emptyMap()))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("The Task[id=" + caseTaskId + ", key=")
                .hasMessageEndingWith("] is created by the cmmn engine and should be completed via the cmmn engine API");
    }

}

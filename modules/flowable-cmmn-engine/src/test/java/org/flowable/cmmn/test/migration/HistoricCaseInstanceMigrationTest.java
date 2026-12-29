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

package org.flowable.cmmn.test.migration;

import tools.jackson.core.JacksonException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.assertj.core.api.ThrowableAssert;
import org.flowable.cmmn.api.history.HistoricCaseInstance;
import org.flowable.cmmn.api.history.HistoricPlanItemInstance;
import org.flowable.cmmn.api.migration.HistoricCaseInstanceMigrationDocument;
import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.api.runtime.PlanItemInstanceState;
import org.flowable.cmmn.engine.impl.migration.HistoricCaseInstanceMigrationDocumentConverter;
import org.flowable.cmmn.engine.test.impl.CmmnHistoryTestHelper;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.impl.history.HistoryLevel;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.junit.jupiter.api.Test;

public class HistoricCaseInstanceMigrationTest extends AbstractCaseMigrationTest {

    @Test
    void withSimpleOneTaskCase() {
        // Arrange
        deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml");
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseDefinition destinationDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/two-task.cmmn.xml");
        
        Task task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
        cmmnTaskService.complete(task.getId());

        // Act
        cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition(destinationDefinition.getId())
                .migrate(caseInstance.getId());

        if (CmmnHistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.ACTIVITY, cmmnEngineConfiguration)) {
            // Assert
            HistoricCaseInstance historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance.getId())
                    .singleResult();
            
            assertHistoricCaseInstanceValues(historicCaseInstanceAfterMigration, caseInstance, destinationDefinition);
        }
    }
    
    @Test
    void withRunningOneTaskCase() {
        // Arrange
        deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml");
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseDefinition destinationDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/two-task.cmmn.xml");

        // Act
        assertThatThrownBy(() -> {
            cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition(destinationDefinition.getId())
                .migrate(caseInstance.getId());
        }).isInstanceOf(FlowableIllegalStateException.class).hasMessageContaining("Historic case instance has not ended");
    }
    
    @Test
    void migrateMultipleOneTaskCasesWithCaseDefinitionId() {
        // Arrange
        CaseDefinition originalCaseDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml");
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseInstance caseInstance2 = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseInstance caseInstance3 = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseDefinition destinationDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/two-task.cmmn.xml");
        
        Task task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
        cmmnTaskService.complete(task.getId());
        
        task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance2.getId()).singleResult();
        cmmnTaskService.complete(task.getId());

        // Act
        cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition(destinationDefinition.getId())
                .migrateHistoricCaseInstances(originalCaseDefinition.getId());

        if (CmmnHistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.ACTIVITY, cmmnEngineConfiguration)) {
            // Assert
            HistoricCaseInstance historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance.getId())
                    .singleResult();
            
            assertHistoricCaseInstanceValues(historicCaseInstanceAfterMigration, caseInstance, destinationDefinition);
            
            historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance2.getId())
                    .singleResult();
            
            assertHistoricCaseInstanceValues(historicCaseInstanceAfterMigration, caseInstance2, destinationDefinition);
            
            historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance3.getId())
                    .singleResult();
            
            assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionId()).isEqualTo(originalCaseDefinition.getId());
        }
    }
    
    @Test
    void migrateMultipleOneTaskCasesWithCaseDefinitionKey() {
        // Arrange
        CaseDefinition originalCaseDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml");
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseInstance caseInstance2 = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseInstance caseInstance3 = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        CaseDefinition destinationDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/two-task.cmmn.xml");
        
        Task task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult();
        cmmnTaskService.complete(task.getId());
        
        task = cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance2.getId()).singleResult();
        cmmnTaskService.complete(task.getId());

        // Act
        cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition(destinationDefinition.getId())
                .migrateHistoricCaseInstances(originalCaseDefinition.getKey(), 1, "");

        if (CmmnHistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.ACTIVITY, cmmnEngineConfiguration)) {
            // Assert
            HistoricCaseInstance historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance.getId())
                    .singleResult();
            
            assertHistoricCaseInstanceValues(historicCaseInstanceAfterMigration, caseInstance, destinationDefinition);
            
            historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance2.getId())
                    .singleResult();
            
            assertHistoricCaseInstanceValues(historicCaseInstanceAfterMigration, caseInstance2, destinationDefinition);
            
            historicCaseInstanceAfterMigration = cmmnHistoryService.createHistoricCaseInstanceQuery()
                    .caseInstanceId(caseInstance3.getId())
                    .singleResult();
            
            assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionId()).isEqualTo(originalCaseDefinition.getId());
        }
    }
    
    protected void assertHistoricCaseInstanceValues(HistoricCaseInstance historicCaseInstanceAfterMigration, CaseInstance caseInstance, CaseDefinition destinationDefinition) {
        assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionId()).isEqualTo(destinationDefinition.getId());
        assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionKey()).isEqualTo("testCase");
        assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionName()).isEqualTo("Two Task Test Case");
        assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionVersion()).isEqualTo(2);
        assertThat(historicCaseInstanceAfterMigration.getCaseDefinitionDeploymentId()).isEqualTo(destinationDefinition.getDeploymentId());
        List<HistoricPlanItemInstance> planItemInstances = cmmnHistoryService.createHistoricPlanItemInstanceQuery()
                .planItemInstanceCaseInstanceId(caseInstance.getId())
                .list();
        assertThat(planItemInstances).hasSize(1);
        assertThat(planItemInstances)
                .extracting(HistoricPlanItemInstance::getCaseDefinitionId)
                .containsOnly(destinationDefinition.getId());
        assertThat(planItemInstances)
                .extracting(HistoricPlanItemInstance::getName)
                .containsExactlyInAnyOrder("Task 1");
        assertThat(planItemInstances)
                .extracting(HistoricPlanItemInstance::getState)
                .containsOnly(PlanItemInstanceState.COMPLETED);
    
        List<HistoricTaskInstance> historicTasks = cmmnHistoryService.createHistoricTaskInstanceQuery().caseInstanceId(caseInstance.getId()).list();
        assertThat(historicTasks).hasSize(1);
        for (HistoricTaskInstance historicTask : historicTasks) {
            assertThat(historicTask.getScopeDefinitionId()).isEqualTo(destinationDefinition.getId());
        }
    }

    @Test
    void migrationWithMissingArguments() {
        HistoricCaseInstanceMigrationDocument historicDocument = cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition("test")
                .getHistoricCaseInstanceMigrationDocument();

        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstance(null, historicDocument), "Must specify a historic case instance id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstance("test", null), "Must specify a historic case instance migration document to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition(null, historicDocument), "Must specify a case definition id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition("test", null), "Must specify a historic case instance migration document to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition(null, 1, "", historicDocument), "Must specify a case definition id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition("test", 1, null, historicDocument), "Must specify a case definition tenant id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition("test", 1, "", null), "Must specify a historic case instance migration document to migrate");
        assertMissingArgument(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition("test", -1, "", historicDocument), "Cannot migrate case(es), not enough information");
        assertMissingArgument(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition(null, historicDocument), "Must specify a case definition id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition("test", null), "Must specify a historic case instance migration document to migrate");
        assertMissingArgument(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition(null, 1, "", historicDocument), "Must specify a case definition id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition("test", 1, null, historicDocument), "Must specify a case definition tenant id to migrate");
        assertMissingArgument(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition("test", 1, "", null), "Must specify a historic case instance migration document to migrate");
        assertMissingArgument(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition("test", -1, "", historicDocument), "Cannot migrate historic case instances, not enough information");
    }

    @Test
    void migrationWithUnknownIds() {
        CaseDefinition caseDefinition = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml");
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").start();
        cmmnTaskService.complete(cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult().getId());
        HistoricCaseInstanceMigrationDocument document = cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition(caseDefinition.getId())
                .getHistoricCaseInstanceMigrationDocument();
        HistoricCaseInstanceMigrationDocument unknownTarget = cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition("unknown")
                .getHistoricCaseInstanceMigrationDocument();
        String unknownTargetMessage = "Cannot find the case definition to migrate to, identified by [id:'unknown']";
        String unknownSourceMessage = "no case definition deployed with key 'unknown'";

        assertNotFound(() -> cmmnMigrationService.migrateHistoricCaseInstance("unknown", document),
                "Cannot find the historic case instance to migrate, with id unknown");
        assertNotFound(() -> cmmnMigrationService.migrateHistoricCaseInstance(caseInstance.getId(), unknownTarget), unknownTargetMessage);
        assertNotFound(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition(caseDefinition.getId(), unknownTarget), unknownTargetMessage);
        assertNotFound(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition(caseDefinition.getId(), unknownTarget), unknownTargetMessage);
        assertNotFound(() -> cmmnMigrationService.migrateHistoricCaseInstancesOfCaseDefinition("unknown", 1, "", document), unknownSourceMessage);
        assertNotFound(() -> cmmnMigrationService.batchMigrateHistoricCaseInstancesOfCaseDefinition("unknown", 1, "", document), unknownSourceMessage);
    }

    @Test
    void migrationDocumentThatCannotBeParsed() {
        assertThatThrownBy(() -> HistoricCaseInstanceMigrationDocumentConverter.convertFromJson("{ secretContent"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Error parsing Historic Case Instance Migration Document")
                .hasCauseInstanceOf(JacksonException.class);
    }

    @Test
    void migrationToOtherTenant() {
        deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml", "tenant1");
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("testCase").tenantId("tenant1").start();
        cmmnTaskService.complete(cmmnTaskService.createTaskQuery().caseInstanceId(caseInstance.getId()).singleResult().getId());
        CaseDefinition target = deployCaseDefinition("test1", "org/flowable/cmmn/test/migration/one-task.cmmn.xml", "tenant2");

        assertThatThrownBy(() -> cmmnMigrationService.createHistoricCaseInstanceMigrationBuilder()
                .migrateToCaseDefinition(target.getId())
                .migrate(caseInstance.getId()))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Tenant mismatch between Historic Case Instance ('tenant1') and Case Definition ('tenant2') to migrate to");
    }

    protected void assertMissingArgument(ThrowableAssert.ThrowingCallable callable, String message) {
        assertThatThrownBy(callable)
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(message);
    }

    protected void assertNotFound(ThrowableAssert.ThrowingCallable callable, String message) {
        assertThatThrownBy(callable)
                .isInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessage(message);
    }
}

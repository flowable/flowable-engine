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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.Map;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.repository.Deployment;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

/**
 * An out parameter is evaluated with the child instance, but it is modeled on the task of the parent.
 */
class OutParameterFailureTest extends AbstractProcessEngineIntegrationTest {

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/OutParameterFailureTest.processTask.cmmn")
    void failureOfProcessTaskPointsToTheParentCase() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/OutParameterFailureTest.childProcess.bpmn20.xml")
                .deploy();
        try {
            cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("parentCase").start();
            Task task = processEngineTaskService.createTaskQuery().singleResult();

            assertFailure(() -> processEngineTaskService.complete(task.getId()),
                    FlowableFailureCodes.EXPRESSION_FAILED, ScopeTypes.CMMN, "parentCase");
            assertFailure(() -> processEngineTaskService.complete(task.getId(), Map.of(), Map.of("missing", new BusinessErrorBean())),
                    FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, ScopeTypes.CMMN, "parentCase");
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/OutParameterFailureTest.childCase.cmmn")
    void failureOfCaseTaskPointsToTheParentProcess() {
        Deployment deployment = processEngineRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/OutParameterFailureTest.caseTask.bpmn20.xml")
                .deploy();
        try {
            processEngineRuntimeService.startProcessInstanceByKey("parentProcess");
            Task task = cmmnTaskService.createTaskQuery().singleResult();

            assertFailure(() -> cmmnTaskService.complete(task.getId()),
                    FlowableFailureCodes.EXPRESSION_FAILED, ScopeTypes.BPMN, "parentProcess");
            assertFailure(() -> cmmnTaskService.complete(task.getId(), Map.of(), Map.of("missing", new BusinessErrorBean())),
                    FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, ScopeTypes.BPMN, "parentProcess");
        } finally {
            processEngineRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    protected void assertFailure(ThrowingCallable callable, String failureCode, String definitionType, String definitionKey) {
        FlowableException exception = catchThrowableOfType(FlowableException.class, callable);
        assertThat(exception).isNotNull();
        assertThat(exception.getFailureCode()).isEqualTo(failureCode);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getDefinition().getType()).isEqualTo(definitionType);
            assertThat(detail.getDefinition().getKey()).isEqualTo(definitionKey);
            assertThat(detail.getElement().getId()).isEqualTo("startChild");
            assertThat(detail.getElement().getName()).isEqualTo("Start child");
        });
    }

    public static class BusinessErrorBean {

        public Object getTotal() {
            throw new BpmnError("noTotal", "No total");
        }
    }
}

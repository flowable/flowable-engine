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
package org.flowable.cmmn.test.el;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.api.runtime.PlanItemInstance;
import org.flowable.cmmn.engine.delegate.CmmnFault;
import org.flowable.cmmn.engine.impl.cfg.StandaloneInMemCmmnEngineConfiguration;
import org.flowable.cmmn.engine.impl.failure.CmmnFailureDetailEnhancer;
import org.flowable.cmmn.engine.impl.persistence.entity.CaseInstanceEntity;
import org.flowable.cmmn.engine.impl.repository.CaseDefinitionUtil;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.cmmn.test.FlowableCmmnTestCase;
import org.flowable.cmmn.test.runtime.FaultTransitionTest;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.api.delegate.event.AbstractFlowableEventListener;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableExceptionEvent;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.el.DefaultExpressionManager;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.job.api.Job;
import org.flowable.task.api.Task;
import org.flowable.variable.service.impl.el.NoExecutionVariableScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExpressionFailureTest extends FlowableCmmnTestCase {

    @Test
    @CmmnDeployment
    void unknownPropertyInServiceTask() {
        FlowableFailureDetail detail = failureDetailOf(() -> cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("failingCase").start());

        assertDefinition(detail, "failingCase", "Failing case");
        assertElement(detail, "calculate", "Calculate total");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "${missing.name}   | expression-unknown-property | Unknown property 'missing' used in expression '${missing.name}'",
            "${bean.missing()} | expression-unknown-method | Unknown method 'missing' used in expression '${bean.missing()}'",
            "${customer + 1}   | expression-evaluation | Cannot convert String to Double in expression '${customer + 1}'",
            "${bean.call()}    | expression-invocation-failed | No price list"
    })
    void failedExpression(String expression, String detailCode, String detailMessage) {
        deployExpression(expression);

        FlowableFailureDetail detail = failureDetailOf(() -> startCase(new FlowableObjectNotFoundException("No price list")));

        assertThat(detail.getCode()).isEqualTo(detailCode);
        assertThat(detail.getMessage()).isEqualTo(detailMessage);
        assertDefinition(detail, "failingCase", "Failing case");
        assertElement(detail, "calculate", "Calculate total");
    }

    @Test
    void invokedCodeThrowsUnexpectedException() {
        deployExpression("${bean.call()}");
        IllegalStateException unexpectedException = new IllegalStateException("unexpected");

        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startCase(unexpectedException));

        assertThat(exception)
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessageStartingWith("Error while evaluating expression: ${bean.call()} with PlanItemInstance")
                .hasMessageNotContaining("unexpected")
                .hasRootCause(unexpectedException);
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    protected void deployExpression(String expression) {
        addDeploymentForAutoCleanup(cmmnRepositoryService.createDeployment()
                .addString("case.cmmn", """
                        <definitions xmlns="http://www.omg.org/spec/CMMN/20151109/MODEL" xmlns:flowable="http://flowable.org/cmmn" targetNamespace="Examples">
                            <case id="failingCase" name="Failing case">
                                <casePlanModel id="planModel" name="Plan model">
                                    <planItem id="planItem1" definitionRef="calculate"/>
                                    <task id="calculate" name="Calculate total" flowable:type="java" flowable:expression="%s"/>
                                </casePlanModel>
                            </case>
                        </definitions>
                        """.formatted(expression))
                .deploy());
    }

    protected void startCase(RuntimeException exception) {
        cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("failingCase")
                .variable("customer", "john@acme.com")
                .transientVariable("bean", new ThrowingBean(exception))
                .start();
    }

    @Test
    @CmmnDeployment
    void failureInStage() {
        FlowableFailureDetail detail = failureDetailOf(() -> cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("failingCase").start());

        assertDefinition(detail, "failingCase", "Failing case");
        assertElement(detail, "calculate", "Calculate total");
    }

    @Test
    @CmmnDeployment
    void failureInTaskListenerPointsToTheTask() {
        cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("reviewCase").variable("customer", "john@acme.com").start();
        Task task = cmmnTaskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Review john@acme.com");

        FlowableFailureDetail detail = failureDetailOf(() -> cmmnTaskService.complete(task.getId()));

        assertDefinition(detail, "reviewCase", "Review case");
        assertElement(detail, "review", "Review ${customer}");
        assertThat(detail.getMessage()).doesNotContain("john@acme.com");
    }

    @Test
    @CmmnDeployment(resources = {
            "org/flowable/cmmn/test/el/ExpressionFailureTest.failureInChildInstancePointsToTheChild.cmmn",
            "org/flowable/cmmn/test/el/ExpressionFailureTest.failureInChildInstancePointsToTheChild.child.cmmn"
    })
    void failureInChildInstancePointsToTheChild() {
        FlowableFailureDetail detail = failureDetailOf(() -> cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("parentCase").start());

        assertDefinition(detail, "childCase", "Child case");
        assertElement(detail, "childTask", "Child task");
    }

    @Test
    @CmmnDeployment(resources = {
            "org/flowable/cmmn/test/el/ExpressionFailureTest.failureInOutParameterPointsToTheCaseTask.cmmn",
            "org/flowable/cmmn/test/runtime/oneTaskCase.cmmn"
    })
    void failureInOutParameterPointsToTheCaseTask() {
        cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("parentCase").start();
        CaseInstance childCase = cmmnRuntimeService.createCaseInstanceQuery().caseDefinitionKey("oneTaskCase").singleResult();
        PlanItemInstance childTask = cmmnRuntimeService.createPlanItemInstanceQuery().caseInstanceId(childCase.getId()).singleResult();

        FlowableFailureDetail detail = failureDetailOf(() -> cmmnRuntimeService.triggerPlanItemInstance(childTask.getId()));

        assertDefinition(detail, "parentCase", "Parent case");
        assertElement(detail, "startChild", "Start child");
    }

    @Test
    @CmmnDeployment(resources = {
            "org/flowable/cmmn/test/el/ExpressionFailureTest.failureInOutParameterPointsToTheCaseTask.cmmn",
            "org/flowable/cmmn/test/runtime/oneTaskCase.cmmn"
    })
    void failureInOutParameterOfTriggeredCaseTaskPointsToTheCaseTask() {
        cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("parentCase").start();
        PlanItemInstance caseTask = cmmnRuntimeService.createPlanItemInstanceQuery().planItemDefinitionId("startChild").singleResult();

        FlowableFailureDetail detail = failureDetailOf(() -> cmmnRuntimeService.triggerPlanItemInstance(caseTask.getId()));

        assertDefinition(detail, "parentCase", "Parent case");
        assertElement(detail, "startChild", "Start child");
    }

    @Test
    @CmmnDeployment
    void faultOfAssigneePointsToTheTask() {
        CmmnFault fault = new CmmnFault("noManager", "No manager found");

        assertThatThrownBy(() -> cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("assigneeCase")
                .transientVariable("faultBean", new FaultTransitionTest.FaultBean(fault))
                .start())
                .isSameAs(fault);

        assertThat(fault.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        assertThat(fault.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getMessage()).isEqualTo("No manager found");
            assertDefinition(detail, "assigneeCase", "Assignee case");
            assertElement(detail, "approve", "Approve order");
        });
    }

    @Test
    @CmmnDeployment
    void failureInIfPartDuringFault() {
        FlowableException exception = expressionFailureOf(() -> cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("failingCase")
                .transientVariable("faultBean", new FaultTransitionTest.FaultBean(new CmmnFault("calculationFault", "Secret message")))
                .start());

        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertDefinition(detail, "failingCase", "Failing case");
        assertElement(detail, "review", "Review");
        assertThat(exception.getMessage())
                .contains("with CmmnFaultVariableContainer[delegate=PlanItemInstance")
                .doesNotContain("calculationFault", "Secret message");
    }

    @Test
    @CmmnDeployment
    void asyncJobFailure() {
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("asyncCase").start();
        Job job = cmmnManagementService.createJobQuery().caseInstanceId(caseInstance.getId()).singleResult();

        JobFailureListener listener = new JobFailureListener();
        cmmnEngineConfiguration.getEventDispatcher().addEventListener(listener, FlowableEngineEventType.JOB_EXECUTION_FAILURE);
        try {
            assertThatThrownBy(() -> cmmnManagementService.executeJob(job.getId())).isInstanceOf(FlowableIllegalStateException.class);
        } finally {
            cmmnEngineConfiguration.getEventDispatcher().removeEventListener(listener);
        }

        Job failedJob = cmmnManagementService.createTimerJobQuery().caseInstanceId(caseInstance.getId()).singleResult();
        assertThat(failedJob.getExceptionMessage()).contains("definitionId: secondTask");

        assertThat(listener.failures).singleElement().isInstanceOfSatisfying(FlowableException.class, failure -> {
            assertThat(failure.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
            assertThat(failure.getFailureDetails()).singleElement().satisfies(detail -> {
                assertDefinition(detail, "asyncCase", "Async case");
                assertElement(detail, "secondTask", "Second task");
            });
        });
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneTaskCase.cmmn")
    void failureOnCaseInstanceHasNoElement() {
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("oneTaskCase").start();
        Expression expression = cmmnEngineConfiguration.getExpressionManager().createExpression("${missing.total}");

        FlowableFailureDetail detail = failureDetailOf(() -> cmmnEngineConfiguration.getCommandExecutor().execute(commandContext -> expression.getValue(
                (CaseInstanceEntity) cmmnRuntimeService.createCaseInstanceQuery().caseInstanceId(caseInstance.getId()).singleResult())));

        assertDefinition(detail, "oneTaskCase", "oneTaskCaseName");
        assertThat(detail.getElement()).isNull();
    }

    @Test
    void failureInCandidateStarterHasTheDefinition() {
        FlowableFailureDetail detail = failureDetailOf(() -> cmmnRepositoryService.createDeployment()
                .addString("candidate.cmmn", """
                        <definitions xmlns="http://www.omg.org/spec/CMMN/20151109/MODEL" xmlns:flowable="http://flowable.org/cmmn" targetNamespace="Examples">
                            <case id="candidateCase" name="Candidate case" flowable:candidateStarterUsers="${missing.users}">
                                <casePlanModel id="planModel" name="Plan model"/>
                            </case>
                        </definitions>
                        """)
                .deploy());

        // The definition is not deployed, there is nothing that can be found with its id
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getKey()).isEqualTo("candidateCase");
        assertThat(detail.getDefinition().getName()).isEqualTo("Candidate case");
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.CMMN);
        assertThat(detail.getElement()).isNull();
        assertThat(cmmnRepositoryService.createDeploymentQuery().count()).isZero();
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneTaskCase.cmmn")
    void failureWithDeployedDefinitionHasTheDefinition() {
        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery().singleResult();
        Expression expression = cmmnEngineConfiguration.getExpressionManager().createExpression("${missing.total}");

        FlowableFailureDetail detail = failureDetailOf(() -> cmmnEngineConfiguration.getCommandExecutor()
                .execute(commandContext -> expression.getValue(CaseDefinitionUtil.createVariableContainer(caseDefinition))));

        assertDefinition(detail, "oneTaskCase", "oneTaskCaseName");
        assertThat(detail.getElement()).isNull();
    }

    @Test
    void failureOnUnknownContainerHasNoLocation() {
        Expression expression = cmmnEngineConfiguration.getExpressionManager().createExpression("${missing.total}");

        FlowableFailureDetail detail = failureDetailOf(() -> expression.getValue(new NoExecutionVariableScope()));

        assertThat(detail.getDefinition()).isNull();
        assertThat(detail.getElement()).isNull();
    }

    @Test
    void enhancerIsSetOnCustomExpressionManager() {
        DefaultExpressionManager expressionManager = new DefaultExpressionManager(Collections.emptyMap());
        initExpressionManager(expressionManager);

        assertThat(expressionManager.getFailureDetailEnhancer()).isInstanceOf(CmmnFailureDetailEnhancer.class);
    }

    @Test
    void customEnhancerIsNotReplaced() {
        FailureDetailEnhancer customEnhancer = (detail, variableContainer) -> { };
        DefaultExpressionManager expressionManager = new DefaultExpressionManager(Collections.emptyMap());
        expressionManager.setFailureDetailEnhancer(customEnhancer);
        initExpressionManager(expressionManager);

        assertThat(expressionManager.getFailureDetailEnhancer()).isSameAs(customEnhancer);
    }

    protected void initExpressionManager(DefaultExpressionManager expressionManager) {
        StandaloneInMemCmmnEngineConfiguration configuration = new StandaloneInMemCmmnEngineConfiguration();
        configuration.setExpressionManager(expressionManager);
        configuration.initFunctionDelegates();
        configuration.initAstFunctionCreators();
        configuration.initFailureDetailEnhancer();
        configuration.initExpressionManager();
    }

    protected FlowableFailureDetail failureDetailOf(ThrowingCallable callable) {
        return expressionFailureOf(callable).getFailureDetails().get(0);
    }

    protected FlowableException expressionFailureOf(ThrowingCallable callable) {
        FlowableException exception = catchThrowableOfType(FlowableException.class, callable);
        assertThat(exception).isInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        return exception;
    }

    protected void assertDefinition(FlowableFailureDetail detail, String key, String name) {
        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery().caseDefinitionKey(key).singleResult();
        assertThat(detail.getDefinition()).isNotNull();
        assertThat(detail.getDefinition().getId()).isEqualTo(caseDefinition.getId());
        assertThat(detail.getDefinition().getKey()).isEqualTo(key);
        assertThat(detail.getDefinition().getName()).isEqualTo(name);
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.CMMN);
    }

    protected void assertElement(FlowableFailureDetail detail, String id, String name) {
        assertThat(detail.getElement()).isNotNull();
        assertThat(detail.getElement().getId()).isEqualTo(id);
        assertThat(detail.getElement().getName()).isEqualTo(name);
    }

    public static class ThrowingBean {

        protected final RuntimeException exception;

        public ThrowingBean(RuntimeException exception) {
            this.exception = exception;
        }

        public Object call() {
            throw exception;
        }
    }

    protected static class JobFailureListener extends AbstractFlowableEventListener {

        protected final List<Throwable> failures = new ArrayList<>();

        @Override
        public void onEvent(FlowableEvent event) {
            failures.add(((FlowableExceptionEvent) event).getCause());
        }

        @Override
        public boolean isFailOnException() {
            return true;
        }
    }
}

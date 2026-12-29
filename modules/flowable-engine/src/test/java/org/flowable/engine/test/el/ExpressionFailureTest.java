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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flowable.common.engine.api.FlowableConflictException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableForbiddenException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.api.FlowableTaskAlreadyClaimedException;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.api.delegate.event.AbstractFlowableEventListener;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableExceptionEvent;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.DefaultExpressionManager;
import org.flowable.common.engine.impl.el.VariableContainerWrapper;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.common.engine.impl.javax.el.PropertyNotFoundException;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.flowable.engine.impl.delegate.FlowableCollectionHandler;
import org.flowable.engine.impl.failure.ProcessFailureDetailEnhancer;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.job.api.Job;
import org.flowable.task.api.Task;
import org.flowable.variable.service.impl.el.NoExecutionVariableScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.node.ObjectNode;

class ExpressionFailureTest extends PluggableFlowableTestCase {

    @Test
    @Deployment
    void unknownPropertyInServiceTask() {
        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.startProcessInstanceByKey("failingProcess"));

        assertDefinition(detail, "failingProcess", "Failing process");
        assertElement(detail, "calculate", "Calculate total");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "${missing.name}   | expression-unknown-property | Unknown property 'missing' used in expression '${missing.name}'",
            "${bean.missing}   | expression-unknown-property | Unknown property 'missing' used in expression '${bean.missing}'",
            "${person.missing} | expression-unknown-property | Unknown property 'missing' used in expression '${person.missing}'",
            // The name of the property is the value of a variable
            "${bean[customer]} | expression-unknown-property | Unknown property used in expression '${bean[customer]}'",
            "${bean.missing()} | expression-unknown-method | Unknown method 'missing' used in expression '${bean.missing()}'",
            "${customer + 1}   | expression-evaluation | Cannot convert String to Double in expression '${customer + 1}'",
            "${-bean}          | expression-evaluation | Error while evaluating expression '${-bean}'"
    })
    void failedExpression(String expression, String detailCode, String detailMessage) {
        deployExpression(expression);

        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startProcess(null));

        assertExpressionFailure(exception, detailCode, detailMessage);
        assertThat(exception).hasMessageNotContaining("john@acme.com");
    }

    static Stream<FlowableException> clientExceptions() {
        return Stream.of(
                new FlowableIllegalArgumentException("No price list"),
                new FlowableIllegalStateException("No price list"),
                new FlowableObjectNotFoundException("No price list"),
                new FlowableForbiddenException("No price list"),
                new FlowableConflictException("Price list is locked"),
                new FlowableTaskAlreadyClaimedException("taskId", "kermit")
        );
    }

    @ParameterizedTest
    @MethodSource("clientExceptions")
    void invokedCodeThrowsClientException(FlowableException clientException) {
        deployExpression("${bean.call()}");

        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startProcess(clientException));

        assertExpressionFailure(exception, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, clientException.getMessage());
        assertThat(exception)
                .hasMessageStartingWith("Error while evaluating expression: ${bean.call()} with Execution[")
                .hasMessageEndingWith(": " + clientException.getMessage())
                .hasRootCause(clientException);
    }

    @Test
    void invokedCodeThrowsClientExceptionWithoutMessage() {
        deployExpression("${bean.call()}");

        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startProcess(new FlowableObjectNotFoundException(String.class)));

        assertExpressionFailure(exception, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, "Error while evaluating expression '${bean.call()}'");
    }

    @Test
    void invokedCodeThrowsExceptionWithFailureCode() {
        deployExpression("${bean.call()}");
        FlowableException exception = new FlowableException("Already has a failure");
        exception.setFailureCode("CUSTOM");

        assertThatThrownBy(() -> startProcess(exception)).isSameAs(exception);
        assertThat(exception.getFailureCode()).isEqualTo("CUSTOM");
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    static Stream<RuntimeException> unexpectedExceptions() {
        return Stream.of(
                new IllegalStateException("unexpected"),
                new IllegalStateException("unexpected", new SQLException("connection lost")),
                // An ELException of the invoked code says nothing about this expression
                new ELException("unexpected"),
                new PropertyNotFoundException("unexpected"),
                // Only the exception thrown by the invoked code counts, not what it was caused by
                new IllegalStateException("unexpected", new FlowableIllegalArgumentException("nested")),
                new FlowableOptimisticLockingException("unexpected"),
                new FlowableException("unexpected")
        );
    }

    @ParameterizedTest
    @MethodSource("unexpectedExceptions")
    void invokedCodeThrowsUnexpectedException(RuntimeException unexpectedException) {
        deployExpression("${bean.call()}");

        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startProcess(unexpectedException));

        assertUnexpectedFailure(exception, "${bean.call()}");
        assertThat(exception.getCause().getCause()).isSameAs(unexpectedException);
    }

    @ParameterizedTest
    @ValueSource(strings = { "${bean.value}", "${person.failure}", "${date:format(null)}" })
    void propertyOrFunctionThrowsUnexpectedException(String expression) {
        deployExpression(expression);

        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startProcess(new IllegalStateException("unexpected")));

        assertUnexpectedFailure(exception, expression);
    }

    @Test
    void lookupOfBeanThrowsException() {
        deployExpression("${brokenBean}");
        FlowableException unexpectedException = new FlowableException("Cannot create bean");
        FlowableException clientException = new FlowableIllegalArgumentException("No price list");

        Map<Object, Object> initialBeans = processEngineConfiguration.getExpressionManager().getBeans();
        try {
            processEngineConfiguration.getExpressionManager().setBeans(new FailingBeans(unexpectedException));
            assertThatThrownBy(() -> startProcess(null)).isSameAs(unexpectedException);
            assertThat(unexpectedException.getFailureCode()).isNull();

            processEngineConfiguration.getExpressionManager().setBeans(new FailingBeans(clientException));
            FlowableException exception = catchThrowableOfType(FlowableException.class, () -> startProcess(null));
            assertExpressionFailure(exception, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, "No price list");
            assertThat(exception).hasCause(clientException);
        } finally {
            processEngineConfiguration.getExpressionManager().setBeans(initialBeans);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "#{missing.name} | expression-unknown-property | Unknown property 'missing' used in expression '#{missing.name}'",
            "#{missing}      | expression-evaluation | Error while evaluating expression '#{missing}'",
            "#{person.name}  | expression-evaluation | Error while evaluating expression '#{person.name}'",
            "#{order.number} | expression-evaluation | Cannot convert String to Integer in expression '#{order.number}'"
    })
    void failedExpressionOfFormProperty(String expression, String detailCode, String detailMessage) {
        FlowableException exception = submitFormProperty(expression);

        assertExpressionFailure(exception, detailCode, detailMessage);
        assertThat(exception).hasMessageNotContaining("john@acme.com");
    }

    @Test
    void formPropertyThrowsUnexpectedException() {
        FlowableException exception = submitFormProperty("#{order.status}");

        assertUnexpectedFailure(exception, "#{order.status}");
    }

    protected void deployExpression(String expression) {
        deployTask("<serviceTask id=\"calculate\" name=\"Calculate total\" flowable:expression=\"" + expression + "\"/>");
    }

    protected FlowableException submitFormProperty(String expression) {
        deployTask("""
                <userTask id="calculate" name="Calculate total"><extensionElements>
                    <flowable:formProperty id="field" expression="%s"/>
                </extensionElements></userTask>
                """.formatted(expression));
        runtimeService.startProcessInstanceByKey("failingProcess");
        Task task = taskService.createTaskQuery().singleResult();
        Map<Object, Object> initialBeans = processEngineConfiguration.getExpressionManager().getBeans();
        processEngineConfiguration.getExpressionManager().setBeans(Map.of("person", new Person("kermit"), "order", new Order()));
        try {
            return catchThrowableOfType(FlowableException.class,
                    () -> processEngine.getFormService().submitTaskFormData(task.getId(), new HashMap<>(Map.of("field", "john@acme.com"))));
        } finally {
            processEngineConfiguration.getExpressionManager().setBeans(initialBeans);
        }
    }

    protected void deployTask(String task) {
        deploymentIdsForAutoCleanup.add(repositoryService.createDeployment()
                .addString("process.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Examples">
                            <process id="failingProcess" name="Failing process">
                                <startEvent id="start"/>
                                <sequenceFlow id="flow1" sourceRef="start" targetRef="calculate"/>
                        """ + task + "</process></definitions>")
                .deploy()
                .getId());
    }

    protected void startProcess(RuntimeException exception) {
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("failingProcess")
                .variable("customer", "john@acme.com")
                .transientVariable("bean", new ThrowingBean(exception))
                .transientVariable("person", new Person("kermit"))
                .start();
    }

    protected void assertExpressionFailure(FlowableException exception, String detailCode, String detailMessage) {
        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(detailCode);
            assertThat(detail.getMessage()).isEqualTo(detailMessage);
            assertDefinition(detail, "failingProcess", "Failing process");
            assertElement(detail, "calculate", "Calculate total");
        });
    }

    protected void assertUnexpectedFailure(FlowableException exception, String expression) {
        assertThat(exception)
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessageStartingWith("Error while evaluating expression: " + expression + " with Execution[")
                .hasMessageNotContaining("unexpected")
                .hasCauseInstanceOf(ELException.class);
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    @Test
    void businessErrorOnUnknownContainerHasNoFailure() {
        BpmnError error = new BpmnError("noManager", "No manager found");
        VariableContainer container = new VariableContainerWrapper(Map.of("errorBean", new ErrorBean(error)));
        Expression expression = processEngineConfiguration.getExpressionManager().createExpression("${errorBean.fail()}");

        assertThatThrownBy(() -> expression.getValue(container)).isSameAs(error);
        assertThat(error.getFailureCode()).isNull();
        assertThat(error.getFailureDetails()).isEmpty();
    }

    @Test
    @Deployment
    void failureInSubProcess() {
        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.startProcessInstanceByKey("failingProcess"));

        assertDefinition(detail, "failingProcess", "Failing process");
        assertElement(detail, "calculate", "Calculate total");
    }

    @Test
    @Deployment
    void failureInTaskListenerPointsToTheTask() {
        runtimeService.startProcessInstanceByKey("reviewProcess", Map.of("customer", "john@acme.com"));
        Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Review john@acme.com");

        FlowableFailureDetail detail = failureDetailOf(() -> taskService.complete(task.getId()));

        assertDefinition(detail, "reviewProcess", "Review process");
        assertElement(detail, "review", "Review ${customer}");
        assertThat(detail.getMessage()).doesNotContain("john@acme.com");
    }

    @Test
    @Deployment
    void failureInChildInstancePointsToTheChild() {
        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.startProcessInstanceByKey("parentProcess"));

        assertDefinition(detail, "childProcess", "Child process");
        assertElement(detail, "childTask", "Child task");
    }

    @Test
    @Deployment
    void failureInStartEventOfEventSubProcess() {
        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.startProcessInstanceByKey("failingProcess"));

        assertDefinition(detail, "failingProcess", "Failing process");
    }

    @Test
    @Deployment
    void asyncJobFailure() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("asyncProcess");
        Job job = managementService.createJobQuery().processInstanceId(processInstance.getId()).singleResult();

        JobFailureListener listener = new JobFailureListener();
        processEngineConfiguration.getEventDispatcher().addEventListener(listener, FlowableEngineEventType.JOB_EXECUTION_FAILURE);
        try {
            assertThatThrownBy(() -> managementService.executeJob(job.getId())).isInstanceOf(FlowableIllegalStateException.class);
        } finally {
            processEngineConfiguration.getEventDispatcher().removeEventListener(listener);
        }

        Job failedJob = managementService.createTimerJobQuery().processInstanceId(processInstance.getId()).singleResult();
        assertThat(failedJob.getExceptionMessage()).contains("activity 'secondTask'");
        assertThat(managementService.getTimerJobExceptionStacktrace(failedJob.getId()).lines().limit(2)).containsExactly(
                FlowableIllegalStateException.class.getName() + ": " + failedJob.getExceptionMessage() + " [EXPRESSION_FAILED]",
                "    - Unknown property 'missing' used in expression '${missing.total}' (element 'secondTask', bpmn definition 'asyncProcess')");

        assertThat(listener.failures).singleElement().isInstanceOfSatisfying(FlowableException.class, failure -> {
            assertThat(failure.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
            assertThat(failure.getFailureDetails()).singleElement().satisfies(detail -> {
                assertDefinition(detail, "asyncProcess", "Async process");
                assertElement(detail, "secondTask", "Second task");
            });
        });
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/twoTasksProcess.bpmn20.xml")
    void failureOnProcessInstanceHasNoElement() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("twoTasksProcess");
        Expression expression = processEngineConfiguration.getExpressionManager().createExpression("${missing.total}");

        FlowableFailureDetail detail = failureDetailOf(() -> managementService.executeCommand(commandContext -> expression.getValue(
                (ExecutionEntity) runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult())));

        assertDefinition(detail, "twoTasksProcess", null);
        assertThat(detail.getElement()).isNull();
    }

    @Test
    void failureInCandidateStarterHasTheDefinition() {
        FlowableFailureDetail detail = failureDetailOf(() -> repositoryService.createDeployment()
                .addString("candidate.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Examples">
                            <process id="candidateProcess" name="Candidate process" flowable:candidateStarterUsers="${missing.users}">
                                <startEvent id="start"/>
                            </process>
                        </definitions>
                        """)
                .deploy());

        // The definition is not deployed, there is nothing that can be found with its id
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getKey()).isEqualTo("candidateProcess");
        assertThat(detail.getDefinition().getName()).isEqualTo("Candidate process");
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.BPMN);
        assertThat(detail.getElement()).isNull();
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @Test
    void failureOnUnknownContainerHasNoLocation() {
        Expression expression = processEngineConfiguration.getExpressionManager().createExpression("${missing.total}");

        FlowableFailureDetail detail = failureDetailOf(() -> expression.getValue(new NoExecutionVariableScope()));

        assertThat(detail.getDefinition()).isNull();
        assertThat(detail.getElement()).isNull();
    }

    @Test
    @Deployment
    void failureInNextIterationOfSequentialMultiInstance() {
        ObjectNode order = processEngineConfiguration.getObjectMapper().createObjectNode();
        order.putArray("lines").add("first").add("second");
        runtimeService.startProcessInstanceByKey("multiInstanceProcess", Map.of("order", order));
        Task task = taskService.createTaskQuery().singleResult();

        FlowableFailureDetail detail = failureDetailOf(() -> taskService.complete(task.getId()));

        assertDefinition(detail, "multiInstanceProcess", "Multi instance process");
        assertElement(detail, "lines", "Lines");
    }

    @Test
    @Deployment
    void unexpectedExceptionInNextIterationOfSequentialMultiInstanceIsWrapped() {
        runtimeService.startProcessInstanceByKey("multiInstanceProcess");
        Task task = taskService.createTaskQuery().singleResult();

        assertThatThrownBy(() -> taskService.complete(task.getId(), Map.of("order", "closed")))
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessageStartingWith("Could not execute inner activity behavior of multi instance behavior for ")
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("Order is closed");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/el/ExpressionFailureTest.failureInOutParameterOfDeletedChild.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    void failureInOutParameterOfDeletedChild() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("parentProcess");
        ProcessInstance childInstance = runtimeService.createProcessInstanceQuery().superProcessInstanceId(processInstance.getId()).singleResult();

        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.deleteProcessInstance(childInstance.getId(), null));

        assertDefinition(detail, "parentProcess", "Parent process");
        assertElement(detail, "callChild", "Call child");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/el/ExpressionFailureTest.failureInOutParameterOfDeletedChild.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    void failureInOutParameterPointsToTheCallActivity() {
        runtimeService.startProcessInstanceByKey("parentProcess");
        Task task = taskService.createTaskQuery().singleResult();

        FlowableFailureDetail detail = failureDetailOf(() -> taskService.complete(task.getId()));

        assertDefinition(detail, "parentProcess", "Parent process");
        assertElement(detail, "callChild", "Call child");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/el/ExpressionFailureTest.failureInChildInstanceName.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    void failureInChildInstanceName() {
        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.startProcessInstanceByKey("parentProcess"));

        assertDefinition(detail, "parentProcess", "Parent process");
        assertElement(detail, "callChild", "Call child");
    }

    @Test
    @Deployment
    void businessErrorOfAssigneePointsToTheTask() {
        BpmnError error = new BpmnError("noManager", "No manager found");

        assertThatThrownBy(() -> runtimeService.createProcessInstanceBuilder().processDefinitionKey("assigneeProcess")
                .transientVariable("errorBean", new ErrorBean(error)).start())
                .isSameAs(error)
                .hasMessage("No manager found");

        assertUnhandledAssigneeError(error, "No manager found");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/el/ExpressionFailureTest.businessErrorOfAssigneePointsToTheTask.bpmn20.xml")
    void businessErrorWithoutMessageOfAssigneePointsToTheTask() {
        BpmnError error = new BpmnError("noManager");

        assertThatThrownBy(() -> runtimeService.createProcessInstanceBuilder().processDefinitionKey("assigneeProcess")
                .transientVariable("errorBean", new ErrorBean(error)).start())
                .isSameAs(error);

        assertUnhandledAssigneeError(error, "Business error with code 'noManager' thrown by expression '${errorBean.fail()}'");
    }

    protected void assertUnhandledAssigneeError(BpmnError error, String message) {
        assertThat(error.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        assertThat(error.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
            assertThat(detail.getMessage()).isEqualTo(message);
            assertDefinition(detail, "assigneeProcess", "Assignee process");
            assertElement(detail, "approve", "Approve order");
        });
    }

    @Test
    @Deployment
    void failureInCompensationEventListener() {
        ExpressionEvaluatingListener listener = new ExpressionEvaluatingListener(
                processEngineConfiguration.getExpressionManager().createExpression("${missing.total}"));
        processEngineConfiguration.getEventDispatcher().addEventListener(listener, FlowableEngineEventType.ACTIVITY_COMPENSATE);
        try {
            failureDetailOf(() -> runtimeService.startProcessInstanceByKey("compensationProcess"));
        } finally {
            processEngineConfiguration.getEventDispatcher().removeEventListener(listener);
        }
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/api/variables/callActivityWithCalledElementExpression.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    void failureInCalledElementWhenChangingState() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("calledElementExpression");

        FlowableFailureDetail detail = failureDetailOf(() -> runtimeService.createChangeActivityStateBuilder()
                .processInstanceId(processInstance.getId())
                .moveActivityIdToSubProcessInstanceActivityId("firstTask", "theTask", "callActivity")
                .changeState());

        assertDefinition(detail, "calledElementExpression", null);
        assertElement(detail, "callActivity", null);
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/el/ExpressionFailureTest.unexpectedExceptionInCalledElementWhenChangingState.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    void unexpectedExceptionInCalledElementWhenChangingState() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("calledElementExpression", Map.of("definitionKey", "short"));

        assertThatThrownBy(() -> runtimeService.createChangeActivityStateBuilder()
                .processInstanceId(processInstance.getId())
                .moveActivityIdToSubProcessInstanceActivityId("firstTask", "theTask", "callActivity")
                .changeState())
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessage("Cannot resolve calledElement expression '${definitionKey.substring(10)}' of callActivity 'callActivity'");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/el/ExpressionFailureTest.failureOfOtherDefinitionInCalledElementWhenChangingState.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    void failureOfOtherDefinitionInCalledElementWhenChangingState() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("calledElementExpression");

        FlowableFailureDetail detail;
        Map<Object, Object> initialBeans = processEngineConfiguration.getExpressionManager().getBeans();
        processEngineConfiguration.getExpressionManager().setBeans(Map.of("definitionBean", new OtherDefinitionBean()));
        try {
            detail = failureDetailOf(() -> runtimeService.createChangeActivityStateBuilder()
                    .processInstanceId(processInstance.getId())
                    .moveActivityIdToSubProcessInstanceActivityId("firstTask", "theTask", "callActivity")
                    .changeState());
        } finally {
            processEngineConfiguration.getExpressionManager().setBeans(initialBeans);
        }

        assertThat(detail.getDefinition().getKey()).isEqualTo("otherProcess");
        assertThat(detail.getElement()).isNull();
    }

    @Test
    void enhancerIsSetOnCustomExpressionManager() {
        DefaultExpressionManager expressionManager = new DefaultExpressionManager(Collections.emptyMap());
        initExpressionManager(expressionManager);

        assertThat(expressionManager.getFailureDetailEnhancer()).isInstanceOf(ProcessFailureDetailEnhancer.class);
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
        StandaloneInMemProcessEngineConfiguration configuration = new StandaloneInMemProcessEngineConfiguration();
        configuration.setExpressionManager(expressionManager);
        configuration.initFunctionDelegates();
        configuration.initAstFunctionCreators();
        configuration.initFailureDetailEnhancer();
        configuration.initExpressionManager();
    }

    protected FlowableFailureDetail failureDetailOf(ThrowingCallable callable) {
        FlowableException exception = catchThrowableOfType(FlowableException.class, callable);
        assertThat(exception).isInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        return exception.getFailureDetails().get(0);
    }

    protected void assertDefinition(FlowableFailureDetail detail, String key, String name) {
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().processDefinitionKey(key).singleResult();
        assertThat(detail.getDefinition()).isNotNull();
        assertThat(detail.getDefinition().getId()).isEqualTo(processDefinition.getId());
        assertThat(detail.getDefinition().getKey()).isEqualTo(key);
        assertThat(detail.getDefinition().getName()).isEqualTo(name);
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.BPMN);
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

        public Object getValue() {
            throw exception;
        }
    }

    public record Person(String name) {

        public String failure() {
            throw new IllegalStateException("unexpected");
        }
    }

    public static class Order {

        public void setNumber(Integer number) {
        }

        public void setStatus(String status) {
            throw new IllegalStateException("unexpected");
        }
    }

    protected static class FailingBeans extends HashMap<Object, Object> {

        protected final RuntimeException exception;

        protected FailingBeans(RuntimeException exception) {
            this.exception = exception;
        }

        @Override
        public boolean containsKey(Object key) {
            if ("brokenBean".equals(key)) {
                throw exception;
            }
            return super.containsKey(key);
        }
    }

    public static class ErrorBean {

        protected final BpmnError error;

        public ErrorBean(BpmnError error) {
            this.error = error;
        }

        public String fail() {
            throw error;
        }
    }

    public static class OtherDefinitionBean {

        public String resolveKey() {
            FlowableFailureDetail detail = new FlowableFailureDetail(FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION, "Failure in other process");
            detail.setDefinition(new FlowableFailureDefinition("otherProcess:1:1", "otherProcess", "Other process", ScopeTypes.BPMN));
            FlowableIllegalStateException exception = new FlowableIllegalStateException("Failure in other process");
            exception.setFailureCode(FlowableFailureCodes.EXPRESSION_FAILED);
            exception.setFailureDetails(List.of(detail));
            throw exception;
        }
    }

    public static class ClosedOrderCollectionHandler implements FlowableCollectionHandler {

        @Override
        @SuppressWarnings("rawtypes")
        public Collection resolveCollection(Object collectionValue, DelegateExecution execution) {
            if ("closed".equals(execution.getVariable("order"))) {
                throw new IllegalStateException("Order is closed");
            }
            return List.of("first", "second");
        }
    }

    protected static class ExpressionEvaluatingListener extends AbstractFlowableEventListener {

        protected final Expression expression;

        protected ExpressionEvaluatingListener(Expression expression) {
            this.expression = expression;
        }

        @Override
        public void onEvent(FlowableEvent event) {
            expression.getValue(new NoExecutionVariableScope());
        }

        @Override
        public boolean isFailOnException() {
            return true;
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

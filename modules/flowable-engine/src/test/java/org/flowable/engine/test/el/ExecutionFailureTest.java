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

import java.util.Map;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.repository.Deployment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the failure of an instance that cannot continue because of the way its definition is modeled.
 */
class ExecutionFailureTest extends PluggableFlowableTestCase {

    @AfterEach
    void removeDeployments() {
        for (Deployment deployment : repositoryService.createDeploymentQuery().list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "${size}", "${null}" })
    void conditionExpressionIsNotBoolean(String condition) {
        deployGateway("exclusiveGateway", "<conditionExpression>" + condition + "</conditionExpression>");

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.EXPRESSION_FAILED, Map.of("size", "john@acme.com"));

        assertDetail(detail, FlowableFailureCodes.DETAIL_EXPRESSION_NOT_BOOLEAN,
                "Expression '" + condition + "' does not return true or false", "toLarge", "Large");
    }

    @ParameterizedTest
    @ValueSource(strings = { "'large'", "null" })
    void conditionScriptIsNotBoolean(String script) {
        deployGateway("exclusiveGateway", "<conditionExpression xsi:type=\"tFormalExpression\" language=\"groovy\">" + script + "</conditionExpression>");

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.SCRIPT_FAILED, Map.of());

        assertDetail(detail, FlowableFailureCodes.DETAIL_SCRIPT_NOT_BOOLEAN,
                "The script does not return true or false", "toLarge", "Large");
    }

    @ParameterizedTest
    @ValueSource(strings = { "exclusiveGateway", "inclusiveGateway", "userTask" })
    void noOutgoingSequenceFlow(String elementType) {
        deployGateway(elementType, "<conditionExpression>${size == 'large'}</conditionExpression>");

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.EXECUTION_FAILED, Map.of("size", "small"));

        assertDetail(detail, FlowableFailureCodes.DETAIL_NO_OUTGOING_SEQUENCE_FLOW,
                "No outgoing sequence flow has a condition that is true, and there is no default flow", "check", "Check size");
    }

    @ParameterizedTest
    @CsvSource({ "timeDuration,duration", "timeDate,date", "timeCycle,cycle" })
    void invalidTimer(String elementName, String description) {
        deployTask("<intermediateCatchEvent id=\"task\" name=\"Task\"><timerEventDefinition><" + elementName + ">${wait}</" + elementName
                + "></timerEventDefinition></intermediateCatchEvent>");

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.EXECUTION_FAILED, Map.of("wait", "john@acme.com"));

        assertDetail(detail, FlowableFailureCodes.DETAIL_TIMER_INVALID, "The timer " + description + " '${wait}' is not valid", "task", "Task");
    }

    @Test
    void invalidBoundaryTimerPointsToTheTimer() {
        deployTask("""
                <userTask id="task" name="Task"/>
                <boundaryEvent id="timeout" name="Timeout" attachedToRef="task">
                    <timerEventDefinition><timeDuration>${null}</timeDuration></timerEventDefinition>
                </boundaryEvent>
                """);

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.EXECUTION_FAILED, Map.of());

        assertDetail(detail, FlowableFailureCodes.DETAIL_TIMER_INVALID, "The timer duration '${null}' is not valid", "timeout", "Timeout");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<serviceTask id=\"task\" name=\"Task\" flowable:class=\"com.example.Missing\"/>",
            "<userTask id=\"task\" name=\"Task\"><extensionElements><flowable:taskListener event=\"create\" class=\"com.example.Missing\"/></extensionElements></userTask>",
            "<userTask id=\"task\" name=\"Task\"><extensionElements><flowable:executionListener event=\"start\" class=\"com.example.Missing\"/></extensionElements></userTask>"
    })
    void classNotFound(String task) {
        deployTask(task);

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.EXECUTION_FAILED, Map.of());

        assertDetail(detail, FlowableFailureCodes.DETAIL_CLASS_NOT_FOUND, "Class 'com.example.Missing' was not found", "task", "Task");
    }

    @Test
    void classThatCannotBeInstantiatedIsNotAClientError() {
        deployTask("<serviceTask id=\"task\" flowable:class=\"" + FailingConstructorDelegate.class.getName() + "\"/>");

        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("failingProcess"))
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessageStartingWith("couldn't instantiate class ")
                .hasRootCauseMessage("Not available")
                .satisfies(e -> assertThat(((FlowableException) e).getFailureCode()).isNull());
    }

    @Test
    void syntaxErrorAtRuntimeHasTheLocation() {
        deployTask("<userTask id=\"task\" name=\"Task\" flowable:assignee=\"${customer.\"/>");

        FlowableFailureDetail detail = failureDetailOf(FlowableFailureCodes.EXPRESSION_FAILED, Map.of());

        assertDetail(detail, FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX,
                "Syntax error in expression '${customer.': unexpected end of the expression", "task", "Task");
    }

    protected void deployGateway(String elementType, String condition) {
        deploy("""
                <startEvent id="start"/>
                <sequenceFlow id="flow1" sourceRef="start" targetRef="check"/>
                <%s id="check" name="Check size"/>
                <sequenceFlow id="toLarge" name="Large" sourceRef="check" targetRef="large">%s</sequenceFlow>
                <sequenceFlow id="toEnd" sourceRef="check" targetRef="end"><conditionExpression>${false}</conditionExpression></sequenceFlow>
                <userTask id="large"/>
                <endEvent id="end"/>
                """.formatted(elementType, condition));
    }

    protected void deployTask(String task) {
        deploy("""
                <startEvent id="start"/>
                <sequenceFlow id="flow1" sourceRef="start" targetRef="task"/>
                """ + task);
    }

    protected void deploy(String elements) {
        repositoryService.createDeployment()
                .addString("process.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn"
                                xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" targetNamespace="Examples">
                            <process id="failingProcess" name="Failing process">
                        """ + elements + "</process></definitions>")
                .deploy();
    }

    protected FlowableFailureDetail failureDetailOf(String failureCode, Map<String, Object> variables) {
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> {
            runtimeService.startProcessInstanceByKey("failingProcess", variables);
            // Only reached when the element that fails is a user task
            taskService.complete(taskService.createTaskQuery().singleResult().getId());
        });
        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getFailureCode()).isEqualTo(failureCode);
        assertThat(exception.getFailureDetails()).hasSize(1);
        return exception.getFailureDetails().get(0);
    }

    protected void assertDetail(FlowableFailureDetail detail, String code, String message, String elementId, String elementName) {
        assertThat(detail.getCode()).isEqualTo(code);
        assertThat(detail.getMessage()).isEqualTo(message);
        assertThat(detail.getDefinition().getId()).isEqualTo(repositoryService.createProcessDefinitionQuery().singleResult().getId());
        assertThat(detail.getDefinition().getKey()).isEqualTo("failingProcess");
        assertThat(detail.getDefinition().getName()).isEqualTo("Failing process");
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.BPMN);
        assertThat(detail.getElement().getId()).isEqualTo(elementId);
        assertThat(detail.getElement().getName()).isEqualTo(elementName);
    }

    public static class FailingConstructorDelegate implements JavaDelegate {

        public FailingConstructorDelegate() {
            throw new IllegalStateException("Not available");
        }

        @Override
        public void execute(DelegateExecution execution) {
        }
    }
}

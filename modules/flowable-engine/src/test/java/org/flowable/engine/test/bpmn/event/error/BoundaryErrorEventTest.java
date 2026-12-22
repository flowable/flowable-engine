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
package org.flowable.engine.test.bpmn.event.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.entry;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.delegate.event.AbstractFlowableEventListener;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.el.VariableContainerWrapper;
import org.flowable.common.engine.impl.history.HistoryLevel;
import org.flowable.common.engine.impl.util.CollectionUtil;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.impl.delegate.FlowableCollectionHandler;
import org.flowable.engine.impl.test.HistoryTestHelper;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.engine.test.bpmn.event.error.mapError.BoundaryErrorParentException;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * @author Joram Barrez
 * @author Tijs Rademakers
 */
public class BoundaryErrorEventTest extends PluggableFlowableTestCase {

    @Test
    @Deployment
    public void testCatchErrorOnEmbeddedSubprocess() {
        runtimeService.startProcessInstanceByKey("boundaryErrorOnEmbeddedSubprocess");

        // After process start, usertask in subprocess should exist
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("subprocessTask");

        // After task completion, error end event is reached and caught
        taskService.complete(task.getId());
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("task after catching the error");
    }

    @Test
    public void testThrowErrorWithEmptyErrorCode() {
        assertThatThrownBy(() -> repositoryService.createDeployment().addClasspathResource("org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testThrowErrorWithEmptyErrorCode.bpmn20.xml").deploy())
                .as("exception expected, as there is no matching exception map")
                .isInstanceOf(FlowableException.class);
    }

    @Test
    @Deployment
    public void testCatchErrorOnEmbeddedSubprocessWithEmptyErrorCode() {
        testCatchErrorOnEmbeddedSubprocess();
    }

    @Test
    @Deployment
    public void testCatchErrorOnEmbeddedSubprocessWithoutErrorCode() {
        testCatchErrorOnEmbeddedSubprocess();
    }

    @Test
    @Deployment
    public void testCatchErrorOfInnerSubprocessOnOuterSubprocess() {
        runtimeService.startProcessInstanceByKey("boundaryErrorTest");

        List<org.flowable.task.api.Task> tasks = taskService.createTaskQuery().orderByTaskName().asc().list();
        assertThat(tasks)
                .extracting(Task::getName)
                .containsExactly("Inner subprocess task 1", "Inner subprocess task 2");

        // Completing task 2, will cause the end error event to throw error with code 123
        taskService.complete(tasks.get(1).getId());
        taskService.createTaskQuery().list();
        org.flowable.task.api.Task taskAfterError = taskService.createTaskQuery().singleResult();
        assertThat(taskAfterError.getName()).isEqualTo("task outside subprocess");
    }

    @Test
    @Deployment
    public void testCatchErrorInConcurrentEmbeddedSubprocesses() {
        assertErrorCaughtInConcurrentEmbeddedSubprocesses("boundaryEventTestConcurrentSubprocesses");
    }

    @Test
    @Deployment
    public void testCatchErrorInConcurrentEmbeddedSubprocessesThrownByScriptTask() {
        assertErrorCaughtInConcurrentEmbeddedSubprocesses("catchErrorInConcurrentEmbeddedSubprocessesThrownByScriptTask");
    }

    private void assertErrorCaughtInConcurrentEmbeddedSubprocesses(String processDefinitionKey) {
        // Completing task A will lead to task D
        String procId = runtimeService.startProcessInstanceByKey(processDefinitionKey).getId();
        List<org.flowable.task.api.Task> tasks = taskService.createTaskQuery().orderByTaskName().asc().list();
        assertThat(tasks)
                .extracting(Task::getName)
                .containsExactly("task A", "task B");
        taskService.complete(tasks.get(0).getId());
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("task D");
        taskService.complete(task.getId());
        assertProcessEnded(procId);

        // Completing task B will lead to task C
        runtimeService.startProcessInstanceByKey(processDefinitionKey).getId();
        tasks = taskService.createTaskQuery().orderByTaskName().asc().list();
        assertThat(tasks)
                .extracting(Task::getName)
                .containsExactly("task A", "task B");
        taskService.complete(tasks.get(1).getId());

        tasks = taskService.createTaskQuery().orderByTaskName().asc().list();
        assertThat(tasks)
                .extracting(Task::getName)
                .containsExactly("task A", "task C");
        taskService.complete(tasks.get(1).getId());
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("task A");

        taskService.complete(task.getId());
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("task D");
    }

    @Test
    @Deployment
    public void testDeeplyNestedErrorThrown() {

        // Input = 1 -> error1 will be thrown, which will destroy ALL BUT ONE
        // subprocess, which leads to an end event, which ultimately leads to
        // ending the process instance
        String procId = runtimeService.startProcessInstanceByKey("deeplyNestedErrorThrown").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Nested task");
        taskService.complete(task.getId(), CollectionUtil.singletonMap("input", 1));
        assertProcessEnded(procId);

        // Input == 2 -> error2 will be thrown, leading to a userTask outside
        // all subprocesses
        procId = runtimeService.startProcessInstanceByKey("deeplyNestedErrorThrown").getId();
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Nested task");
        taskService.complete(task.getId(), CollectionUtil.singletonMap("input", 2));
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("task after catch");
        taskService.complete(task.getId());
        assertProcessEnded(procId);
    }

    @Test
    @Deployment
    public void testDeeplyNestedErrorThrownOnlyAutomaticSteps() {
        // input == 1 -> error2 is thrown -> caught on subprocess2 -> end event
        // in subprocess -> proc inst end 1
        String procId = runtimeService.startProcessInstanceByKey("deeplyNestedErrorThrown", CollectionUtil.singletonMap("input", 1)).getId();
        assertProcessEnded(procId);

        HistoricProcessInstance hip;
        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.ACTIVITY, processEngineConfiguration)) {
            hip = historyService.createHistoricProcessInstanceQuery().processInstanceId(procId).singleResult();
            assertThat(hip.getEndActivityId()).isEqualTo("processEnd1");
        }
        // input == 2 -> error2 is thrown -> caught on subprocess1 -> proc inst
        // end 2
        procId = runtimeService.startProcessInstanceByKey("deeplyNestedErrorThrown", CollectionUtil.singletonMap("input", 1)).getId();
        assertProcessEnded(procId);

        if (HistoryTestHelper.isHistoryLevelAtLeast(HistoryLevel.ACTIVITY, processEngineConfiguration)) {
            hip = historyService.createHistoricProcessInstanceQuery().processInstanceId(procId).singleResult();
            assertThat(hip.getEndActivityId()).isEqualTo("processEnd1");
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorOnCallActivity-parent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.subprocess.bpmn20.xml" })
    public void testCatchErrorOnCallActivity() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnCallActivity").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Task in subprocess");

        // Completing the task will reach the end error event,
        // which is caught on the call activity boundary
        taskService.complete(task.getId());
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Escalated Task");

        // Completing the task will end the process instance
        taskService.complete(task.getId());
        assertProcessEnded(procId);
    }
    
    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.multipleErrorsCatch.bpmn20.xml",
        "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.multipleErrorsThrow.bpmn20.xml" })
    public void testCatchMultipleErrorsOnCallActivity() {
        String procId = runtimeService.startProcessInstanceByKey("catchError").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("specificErrorTask");
        
        taskService.complete(task.getId());
        
        assertProcessEnded(procId);
    }
    
    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.multipleErrorsCatch.bpmn20.xml",
        "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.multipleErrorsThrow2.bpmn20.xml" })
    public void testCatchMultipleErrorsOnCallActivityNoSpecificError() {
        String procId = runtimeService.startProcessInstanceByKey("catchError").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("emptyErrorTask");
        
        taskService.complete(task.getId());
        
        assertProcessEnded(procId);
    }
    
    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventCatch.bpmn20.xml",
        "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventThrow.bpmn20.xml" })
    public void testCatchErrorEndEventOnCallActivity() {
        String procId = runtimeService.startProcessInstanceByKey("catchError").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("specificErrorTask");
        
        taskService.complete(task.getId());
        
        assertProcessEnded(procId);
    }
    
    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventCatch.bpmn20.xml",
        "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventThrow2.bpmn20.xml" })
    public void testCatchErrorEndEventOnCallActivityNoSpecificError() {
        String procId = runtimeService.startProcessInstanceByKey("catchError").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getTaskDefinitionKey()).isEqualTo("emptyErrorTask");
        
        taskService.complete(task.getId());
        
        assertProcessEnded(procId);
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventCatchWithParameters.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventThrowWithOutputParameters.bpmn20.xml" })
    public void testCatchErrorEndEventWithOutputParametersOnCallActivity() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("catchError")
                .transientVariable("testVar", "For test")
                .transientVariable("errorMessageToUseVar", "Test error message")
                .start();

        assertThat(runtimeService.getVariables(processInstance.getId()))
                .contains(
                        entry("outVar", "For test"),
                        entry("outExpressionVar", "For test-testing"),
                        entry("errorMessageVar", "Test error message")
                );
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventCatchWithParameters.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.callActivityWithErrorEndEventThrowWithOutputParametersAndErrorMessageFromExpression.bpmn20.xml" })
    public void testCatchErrorEndEventWithOutputParametersAndErrorMessageFromExpressionOnCallActivity() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("catchError")
                .start();

        assertThat(runtimeService.getVariables(processInstance.getId()))
                .contains(
                        entry("outVar", null),
                        entry("outExpressionVar", null),
                        entry("errorMessageVar", "Custom error message")
                );
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.subprocess.bpmn20.xml" })
    public void testUncaughtError() {
        runtimeService.startProcessInstanceByKey("simpleSubProcess");
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Task in subprocess");

        // Completing the task will reach the end error event, which is never caught in the process
        assertThatThrownBy(() -> taskService.complete(task.getId()))
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode 'myError', neither in same process nor in parent process");
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testUncaughtErrorOnCallActivity-parent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.subprocess.bpmn20.xml" })
    public void testUncaughtErrorOnCallActivity() {
        runtimeService.startProcessInstanceByKey("uncaughtErrorOnCallActivity");
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Task in subprocess");

        // Completing the task will reach the end error event, which is never caught in the process
        assertThatThrownBy(() -> taskService.complete(task.getId()))
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode 'myError', neither in same process nor in parent process");
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorThrownByCallActivityOnSubprocess.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.subprocess.bpmn20.xml" })
    public void testCatchErrorThrownByCallActivityOnSubprocess() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnSubprocess").getId();
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Task in subprocess");

        // Completing the task will reach the end error event,
        // which is caught on the call activity boundary
        taskService.complete(task.getId());
        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Escalated Task");

        // Completing the task will end the process instance
        taskService.complete(task.getId());
        assertProcessEnded(procId);
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorThrownByCallActivityOnCallActivity.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.subprocess2ndLevel.bpmn20.xml", "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.subprocess.bpmn20.xml" })
    public void testCatchErrorThrownByCallActivityOnCallActivity() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnCallActivity2ndLevel").getId();

        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Task in subprocess");

        taskService.complete(task.getId());

        task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Escalated Task");

        // Completing the task will end the process instance
        taskService.complete(task.getId());
        assertProcessEnded(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorOnParallelMultiInstance() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnParallelMi").getId();
        List<org.flowable.task.api.Task> tasks = taskService.createTaskQuery().list();
        assertThat(tasks).hasSize(5);

        // Complete two subprocesses, just to make it a bit more complex
        Map<String, Object> vars = new HashMap<>();
        vars.put("throwError", false);
        taskService.complete(tasks.get(2).getId(), vars);
        taskService.complete(tasks.get(3).getId(), vars);

        // Reach the error event
        vars.put("throwError", true);
        taskService.complete(tasks.get(1).getId(), vars);

        assertThat(taskService.createTaskQuery().count()).isZero();
        assertProcessEnded(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorOnSequentialMultiInstance() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnSequentialMi").getId();

        // complete one task
        Map<String, Object> vars = new HashMap<>();
        vars.put("throwError", false);
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        taskService.complete(task.getId(), vars);

        // complete second task and throw error
        vars.put("throwError", true);
        task = taskService.createTaskQuery().singleResult();
        taskService.complete(task.getId(), vars);

        assertProcessEnded(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnServiceTask() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnServiceTask").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnServiceTaskNotCancelActivity() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnServiceTaskNotCancelActiviti").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnServiceTaskWithErrorCode() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnServiceTaskWithErrorCode").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnEmbeddedSubProcess() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnEmbeddedSubProcess").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnEmbeddedSubProcessInduction() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnEmbeddedSubProcessInduction").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorThrownByJavaDelegateOnCallActivity-parent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorThrownByJavaDelegateOnCallActivity-child.bpmn20.xml" })
    public void testCatchErrorThrownByJavaDelegateOnCallActivity() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnCallActivity-parent").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorThrownByJavaDelegateOnCallActivity-child.bpmn20.xml" })
    public void testUncaughtErrorThrownByJavaDelegateOnServiceTask() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnCallActivity-child"))
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode '23', neither in same process nor in parent process");
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testUncaughtErrorThrownByJavaDelegateOnCallActivity-parent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorThrownByJavaDelegateOnCallActivity-child.bpmn20.xml" })
    public void testUncaughtErrorThrownByJavaDelegateOnCallActivity() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("uncaughtErrorThrownByJavaDelegateOnCallActivity-parent"))
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode '23', neither in same process nor in parent process");
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorOnGroovyScriptTask.bpmn20.xml" })
    public void testCatchErrorOnGroovyScriptTask() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnScriptTask").getId();
        assertProcessEnded(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorOnGroovyScriptTaskWithInputParameters() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("catchErrorOnScriptTask")
                .start();

        assertThat(processInstance.getProcessVariables())
                .containsOnly(
                        entry("handledErrorCodeVar", "errorOne"),
                        entry("handledErrorCodeVarWithExpression", "errorOne-testing"),
                        entry("handledErrorMessage", "Error One"),
                        entry("handledCustomParameter", "Custom value")
                );
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testCatchErrorOnJavaScriptScriptTask.bpmn20.xml" })
    public void testCatchErrorOnJavaScriptScriptTask() {
        String procId = runtimeService.startProcessInstanceByKey("catchErrorOnScriptTask").getId();
        assertProcessEnded(procId);
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testUncaughtErrorOnScriptTaskWithEmptyErrorEventDefinition.bpmn20.xml" })
    public void testUncaughtErrorOnScriptTaskWithEmptyErrorEventDefinition() {
        String procId = runtimeService.startProcessInstanceByKey("uncaughtErrorOnScriptTaskWithEmptyErrorEventDefinition").getId();
        assertProcessEnded(procId);
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.testUncaughtErrorOnScriptTask.bpmn20.xml" })
    public void testUncaughtErrorOnScriptTask() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("uncaughtErrorOnScriptTask").getId())
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode 'errorUncaught', neither in same process nor in parent process");
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnMultiInstanceServiceTaskSequential() {
        Map<String, Object> variables = new HashMap<>();
        variables.put("executionsBeforeError", 2);
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnMultiInstanceServiceTaskSequential", variables).getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateOnMultiInstanceServiceTaskParallel() {
        Map<String, Object> variables = new HashMap<>();
        variables.put("executionsBeforeError", 2);
        String procId = runtimeService.startProcessInstanceByKey("catchErrorThrownByJavaDelegateOnMultiInstanceServiceTaskParallel", variables).getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testErrorThrownByJavaDelegateNotCaughtByOtherEventType() {
        String procId = runtimeService.startProcessInstanceByKey("testErrorThrownByJavaDelegateNotCaughtByOtherEventType").getId();
        assertThatErrorHasBeenCaught(procId);
    }

    private void assertThatErrorHasBeenCaught(String procId) {
        // The service task will throw an error event,
        // which is caught on the service task boundary
        assertThat(taskService.createTaskQuery().count()).as("No tasks found in task list.").isEqualTo(1);
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task.getName()).isEqualTo("Escalated Task");

        // Completing the task will end the process instance
        taskService.complete(task.getId());
        assertProcessEnded(procId);
    }

    @Test
    @Deployment
    public void testConcurrentExecutionsInterruptedOnDestroyScope() {

        // this test makes sure that if the first concurrent execution destroys
        // the scope (due to the interrupting boundary catch), the second concurrent
        // execution does not move forward.

        // if the test fails, it produces a constraint violation in db.

        runtimeService.startProcessInstanceByKey("process");
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByExpressionOnServiceTask() {
        String procId = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("testCatchErrorThrownByExpressionOnServiceTask")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start()
                .getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByExpressionInExecutionListener() {
        String procId = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("errorInExecutionListener")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start()
                .getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByExpressionWithFutureOnServiceTask() {
        String procId = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("testCatchErrorThrownByExpressionWithFutureOnServiceTask")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start()
                .getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByDelegateExpressionOnServiceTask() {
        String procId = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("testCatchErrorThrownByDelegateExpressionOnServiceTask")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start()
                .getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Test
    @Deployment
    public void testCatchErrorThrownByJavaDelegateProvidedByDelegateExpressionOnServiceTask() {
        String procId = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("testCatchErrorThrownByJavaDelegateProvidedByDelegateExpressionOnServiceTask")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start()
                .getId();
        assertThatErrorHasBeenCaught(procId);
    }

    @Deployment
    @ParameterizedTest(name = "JavaFutureDelegate via class throws error in {0} should escalate with {1}")
    @MethodSource("argumentsForCatchErrorThrownByFutureJavaDelegateOnServiceTaskWithErrorCode")
    public void testCatchErrorThrownByFutureJavaDelegateOnServiceTaskWithErrorCode(String throwErrorIn, String expectedEscalatedTaskName) {
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("catchErrorThrownByFutureJavaDelegateOnServiceTaskWithErrorCode")
                .variable("throwErrorIn", throwErrorIn)
                .start()
                .getId();

        // The service task will throw an error event,
        // which is caught on the service task boundary
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task).isNotNull();
        assertThat(task.getName()).isEqualTo(expectedEscalatedTaskName);
    }

    @Deployment
    @ParameterizedTest(name = "JavaFutureDelegate via expression throws error in {0} should escalate with {1}")
    @MethodSource("argumentsForCatchErrorThrownByFutureJavaDelegateOnServiceTaskWithErrorCode")
    public void testCatchErrorThrownByFutureJavaDelegateProvidedByDelegateExpressionOnServiceTask(String throwErrorIn, String expectedEscalatedTaskName) {
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("testCatchErrorThrownByFutureJavaDelegateProvidedByDelegateExpressionOnServiceTask")
                .transientVariable("bpmnErrorBean", new ThrowBpmnErrorFutureDelegate())
                .variable("throwErrorIn", throwErrorIn)
                .start()
                .getId();

        // The service task will throw an error event,
        // which is caught on the service task boundary
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task).isNotNull();
        assertThat(task.getName()).isEqualTo(expectedEscalatedTaskName);
    }

    @Test
    @Deployment
    public void catchErrorThrownByTriggerableFutureJavaDelegateProvidedByDelegateExpressionOnServiceTask() {
        String processInstanceId = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("testCatchErrorThrownByFutureJavaDelegateProvidedByDelegateExpressionOnServiceTask")
                .transientVariable("bpmnErrorBean", new TriggerBpmnErrorFutureDelegate())
                .start()
                .getId();

        // The service task will throw an error event,
        runtimeService.trigger(getWaitingExecutionId(processInstanceId), Collections.emptyMap(), Collections.singletonMap("bpmnErrorBean", new TriggerBpmnErrorFutureDelegate()));

        // which is caught on the service task boundary
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();
        assertThat(task).isNotNull();
        assertThat(task.getName()).isEqualTo("Triggered Escalated Task");
    }

    @Test
    @Deployment
    public void testCatchErrorWithInputParametersThrownByExpressionOnServiceTask() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("errorProcess")
                .transientVariable("errorCodeVar", "test123")
                .transientVariable("errorMessageVar", "Test message")
                .transientVariable("customErrorValueVar", "Custom property value")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start();

        Task task = taskService.createTaskQuery().singleResult();
        assertThat(task).isNotNull();
        assertThat(task.getName()).isEqualTo("Escalated Task");

        assertThat(runtimeService.getVariables(processInstance.getId()))
                .containsOnly(
                        entry("handledErrorCodeVar", "test123"),
                        entry("handledErrorCodeVarWithExpression", "test123-testing"),
                        entry("handledErrorMessage", "Test message"),
                        entry("handledCustomParameter", "Custom property value"),
                        entry("fromTransientHandledVar", "Custom property value")
                );
    }

    @Test
    @Deployment
    public void testCatchErrorWithInputParametersThrownByExpressionOnServiceTaskWithCustomVariableContainer() {
        Supplier<Object> errorBean = () -> {
            BpmnError error = new BpmnError("test123", "Test message");
            error.setAdditionalDataContainer(new VariableContainerWrapper(Collections.singletonMap("customErrorProperty", "Custom property value")));
            throw error;
        };
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("errorProcess")
                .transientVariable("bpmnErrorBean", errorBean)
                .start();

        Task task = taskService.createTaskQuery().singleResult();
        assertThat(task).isNotNull();
        assertThat(task.getName()).isEqualTo("Escalated Task");

        assertThat(runtimeService.getVariables(processInstance.getId()))
                .containsOnly(
                        entry("handledErrorCodeVar", "test123"),
                        entry("handledErrorCodeVarWithExpression", "test123-testing"),
                        entry("handledErrorMessage", "Test message"),
                        entry("handledCustomParameter", "Custom property value"),
                        entry("fromTransientHandledVar", "Custom property value")
                );
    }

    @Test
    @Deployment
    public void unhandledErrorHasTheLocationInServiceTask() {
        BpmnError error = unhandledErrorOf(() -> runtimeService.startProcessInstanceByKey("errorProcess"));

        assertThat(error)
                .hasMessage("No catching boundary event found for error with errorCode '23', neither in same process nor in parent process");
        assertUnhandledError(error, "This is a business fault, which can be caught by a BPMN Error Event.", "throwError", "Throw error");
    }

    @Test
    @Deployment
    public void unhandledErrorHasTheLocationInErrorEndEvent() {
        BpmnError error = unhandledErrorOf(() -> runtimeService.startProcessInstanceByKey("errorProcess"));

        // The error end event does not have a message
        String message = "No catching boundary event found for error with errorCode 'myError', neither in same process nor in parent process";
        assertThat(error).hasMessage(message);
        assertUnhandledError(error, message, "throwError", "Throw error");
    }

    @Test
    @Deployment(resources = { "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.unhandledErrorHasTheLocationInCallActivity.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.unhandledErrorHasTheLocationInServiceTask.bpmn20.xml" })
    public void unhandledErrorHasTheLocationInCallActivity() {
        BpmnError error = unhandledErrorOf(() -> runtimeService.startProcessInstanceByKey("parentProcess"));

        assertThat(error)
                .hasMessage("No catching boundary event found for error with errorCode '23', neither in same process nor in parent process");
        assertUnhandledError(error, "This is a business fault, which can be caught by a BPMN Error Event.", "throwError", "Throw error");
    }

    @Test
    @Deployment
    public void unhandledErrorOfMappedExpressionFailureKeepsTheFailure() {
        BpmnError error = unhandledErrorOf(() -> runtimeService.startProcessInstanceByKey("errorProcess"));

        assertThat(error.getErrorCode()).isEqualTo("mappedError");
        assertThat(error.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(error.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY);
            assertLocation(detail, "throwError", "Throw error");
        });
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.mapExceptionForFailedExpression.bpmn20.xml")
    public void mapExceptionForExactlyFlowableExceptionDoesNotMatchFailedExpression() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("exactClass"))
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessageStartingWith("Unknown property used in expression: ${missing.total}");

        assertThat(runtimeService.createProcessInstanceQuery().count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = { "includeChildExceptions", "illegalState" })
    @Deployment(resources = "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.mapExceptionForFailedExpression.bpmn20.xml")
    public void mapExceptionMatchesFailedExpression(String processDefinitionKey) {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey(processDefinitionKey);

        assertThat(taskService.createTaskQuery().processInstanceId(processInstance.getId()).list())
                .extracting(Task::getName)
                .containsExactly("Handle error");
    }

    @Test
    @Deployment
    public void unhandledErrorOfExceptionMappedByCallActivityPointsToTheChild() {
        BpmnError error = unhandledErrorOf(() -> runtimeService.startProcessInstanceByKey("parentProcess",
                Map.of("exceptionClass", BoundaryErrorParentException.class.getName(), "exceptionMessage", "Custom message")));

        assertThat(error.getErrorCode()).isEqualTo("mappedError");
        assertUnhandledError(error,
                "No catching boundary event found for error with errorCode 'mappedError', neither in same process nor in parent process",
                "throwError", "Throw error");
    }

    @Test
    @Deployment
    public void unhandledErrorOfMappedExceptionDoesNotExposeItsMessage() {
        BpmnError error = unhandledErrorOf(() -> runtimeService.startProcessInstanceByKey("errorProcess",
                Map.of("exceptionClass", IllegalStateException.class.getName(), "exceptionMessage", "Cannot connect with secret-value")));

        assertThat(error.getErrorCode()).isEqualTo("mappedError");
        assertThat(error).hasRootCauseMessage("Cannot connect with secret-value");
        assertUnhandledError(error,
                "No catching boundary event found for error with errorCode 'mappedError', neither in same process nor in parent process",
                "throwError", "Throw error");
        assertThat(error.getFailureDetails().get(0).getMessage()).doesNotContain("secret-value");
    }

    @Test
    @Deployment
    public void errorThrownByConditionIsNotCaughtByBoundaryEvent() {
        runtimeService.startProcessInstanceByKey("errorProcess");
        Task task = taskService.createTaskQuery().singleResult();

        FlowableException error = conditionErrorOf(
                () -> taskService.complete(task.getId(), Collections.emptyMap(), Collections.singletonMap("bpmnErrorBean", new BpmnErrorBean())));

        assertThat(error).hasMessage("This is a business fault, which can be caught by a BPMN Error Event.");
        assertUnhandledError(error, "This is a business fault, which can be caught by a BPMN Error Event.", "conditionalFlow", "Approved");
    }

    @Test
    @Deployment
    public void errorThrownByGatewayConditionHasTheSequenceFlow() {
        FlowableException error = conditionErrorOf(() -> runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("errorProcess")
                .transientVariable("bpmnErrorBean", new BpmnErrorBean())
                .start());

        assertThat(error).hasMessage("This is a business fault, which can be caught by a BPMN Error Event.");
        assertUnhandledError(error, "This is a business fault, which can be caught by a BPMN Error Event.", "conditionalFlow", "Approved");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.errorThrownByGatewayConditionHasTheSequenceFlow.bpmn20.xml")
    public void errorWithoutMessageThrownByConditionNamesTheErrorCode() {
        BpmnErrorBean errorBean = new BpmnErrorBean() {

            @Override
            public void throwBpmnError() {
                throw new BpmnError("23");
            }
        };

        FlowableException error = conditionErrorOf(() -> runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("errorProcess")
                .transientVariable("bpmnErrorBean", errorBean)
                .start());

        assertThat(error).hasMessage("Business error with code '23' thrown by the condition");
        assertUnhandledError(error, "Business error with code '23' thrown by the condition", "conditionalFlow", "Approved");
    }

    @Test
    @Deployment
    public void errorThrownByCollectionExpressionIsNotCaughtByEventSubProcess() {
        assertMultiInstanceErrorIsNotCaught();
    }

    @Test
    @Deployment
    public void errorThrownByCollectionExpressionIsNotCaughtByBoundaryEvent() {
        assertMultiInstanceErrorIsNotCaught();
    }

    @Test
    @Deployment
    public void errorThrownByLoopCardinalityIsNotCaughtByEventSubProcess() {
        assertMultiInstanceErrorIsNotCaught();
    }

    protected void assertMultiInstanceErrorIsNotCaught() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("errorProcess");
        Task task = taskService.createTaskQuery().singleResult();

        FlowableException exception = catchThrowableOfType(FlowableException.class,
                () -> taskService.complete(task.getId(), Collections.emptyMap(), Collections.singletonMap("bpmnErrorBean", new BpmnErrorBean())));

        assertThat(exception)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("This is a business fault, which can be caught by a BPMN Error Event.")
                .hasCauseExactlyInstanceOf(BpmnError.class);
        assertUnhandledError(exception, "This is a business fault, which can be caught by a BPMN Error Event.", "review", "Review");

        assertThat(taskService.createTaskQuery().list()).extracting(Task::getName).containsExactly("Prepare");
        assertThat(runtimeService.getActiveActivityIds(processInstance.getId())).containsExactly("prepare");
    }

    @Test
    @Deployment
    public void errorThrownByCollectionHandlerIsCaughtByEventSubProcess() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("errorProcess");
        taskService.complete(taskService.createTaskQuery().singleResult().getId());

        assertThat(taskService.createTaskQuery().list()).extracting(Task::getName).containsExactly("Handle error");
        assertThat(runtimeService.createExecutionQuery().processInstanceId(processInstance.getId()).onlyChildExecutions().list())
                .extracting(Execution::getActivityId)
                .containsExactlyInAnyOrder("errorSubProcess", "handleError");

        taskService.complete(taskService.createTaskQuery().singleResult().getId());
        assertProcessEnded(processInstance.getId());
    }

    public static class BpmnErrorThrowingCollectionHandler implements FlowableCollectionHandler {

        @Override
        @SuppressWarnings("rawtypes")
        public Collection resolveCollection(Object collectionValue, DelegateExecution execution) {
            throw new BpmnError("23");
        }
    }

    @Test
    @Deployment
    public void unhandledErrorOfEventListenerHasTheLocation() {
        runtimeService.startProcessInstanceByKey("errorProcess");
        org.flowable.task.api.Task task = taskService.createTaskQuery().singleResult();

        assertWrappedUnhandledError(() -> taskService.setAssignee(task.getId(), "kermit"), "review", "Review");
    }

    @Test
    @Deployment
    public void unhandledErrorOfEventListenerDuringTaskCreationHasTheLocation() {
        assertWrappedUnhandledError(() -> runtimeService.startProcessInstanceByKey("errorProcess"), "review", "Review");
        assertThat(runtimeService.createProcessInstanceQuery().count()).isZero();
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.errorOfEventListenerOfOtherInstanceIsNotCaughtByBoundaryEvent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.unhandledErrorOfEventListenerHasTheLocation.bpmn20.xml"
    })
    public void errorOfEventListenerOfOtherInstanceIsNotCaughtByBoundaryEvent() {
        runtimeService.startProcessInstanceByKey("errorProcess");
        org.flowable.task.api.Task otherTask = taskService.createTaskQuery().singleResult();

        assertWrappedUnhandledError(() -> runtimeService.startProcessInstanceByKey("assigningProcess", Map.of("otherTaskId", otherTask.getId())),
                "review", "Review");

        assertThat(runtimeService.createProcessInstanceQuery().processDefinitionKey("assigningProcess").count()).isZero();
        assertThat(taskService.createTaskQuery().singleResult())
                .extracting(org.flowable.task.api.Task::getId, org.flowable.task.api.Task::getAssignee)
                .containsExactly(otherTask.getId(), null);
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.businessErrorOfDeletedChildIsNotCaughtByBoundaryEvent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.businessErrorOfDeletedChildIsNotCaughtByBoundaryEvent.parent.bpmn20.xml",
            "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml"
    })
    public void businessErrorOfDeletedChildIsNotCaughtByBoundaryEvent() {
        ProcessInstance parentInstance = runtimeService.startProcessInstanceByKey("parentProcess");
        ProcessInstance childInstance = runtimeService.createProcessInstanceQuery().superProcessInstanceId(parentInstance.getId()).singleResult();

        FlowableException exception;
        Map<Object, Object> initialBeans = processEngineConfiguration.getExpressionManager().getBeans();
        processEngineConfiguration.getExpressionManager().setBeans(Map.of("thrower", new BpmnErrorThrower()));
        try {
            exception = catchThrowableOfType(FlowableException.class,
                    () -> runtimeService.startProcessInstanceByKey("deletingProcess", Map.of("childId", childInstance.getId())));
        } finally {
            processEngineConfiguration.getExpressionManager().setBeans(initialBeans);
        }
        assertThat(exception)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessageStartingWith("Could not complete parent process instance for call activity with process instance execution ")
                .hasCauseExactlyInstanceOf(BpmnError.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getDefinition().getKey()).isEqualTo("parentProcess");
            assertThat(detail.getElement().getId()).isEqualTo("callChild");
        });

        assertThat(runtimeService.createProcessInstanceQuery().processDefinitionKey("deletingProcess").count()).isZero();
        assertThat(taskService.createTaskQuery().singleResult().getProcessInstanceId()).isEqualTo(childInstance.getId());
        assertThat(runtimeService.getActiveActivityIds(parentInstance.getId())).containsExactly("callChild");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.businessErrorOfCompensationListenerIsNotCaughtByBoundaryEvent.bpmn20.xml",
            "org/flowable/engine/test/bpmn/event/error/BoundaryErrorEventTest.businessErrorOfCompensationListenerIsNotCaughtByBoundaryEvent.compensation.bpmn20.xml"
    })
    public void businessErrorOfCompensationListenerIsNotCaughtByBoundaryEvent() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("startingProcess"))
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessageStartingWith("Error while handling compensation event ")
                .hasCauseExactlyInstanceOf(BpmnError.class);

        assertThat(runtimeService.createProcessInstanceQuery().count()).isZero();
        assertThat(taskService.createTaskQuery().count()).isZero();
    }

    public static class DeleteOtherInstanceDelegate implements JavaDelegate {

        @Override
        public void execute(DelegateExecution execution) {
            CommandContextUtil.getProcessEngineConfiguration().getRuntimeService().deleteProcessInstance((String) execution.getVariable("childId"), null);
        }
    }

    public static class StartCompensationProcessDelegate implements JavaDelegate {

        @Override
        public void execute(DelegateExecution execution) {
            CommandContextUtil.getProcessEngineConfiguration().getRuntimeService().startProcessInstanceByKey("compensationProcess");
        }
    }

    public static class BpmnErrorThrower {

        public Object throwError() {
            throw new BpmnError("23");
        }
    }

    public static class BpmnErrorThrowingListener extends AbstractFlowableEventListener {

        @Override
        public void onEvent(FlowableEvent event) {
            throw new BpmnError("23");
        }

        @Override
        public boolean isFailOnException() {
            return true;
        }
    }

    protected void assertWrappedUnhandledError(ThrowingCallable callable, String elementId, String elementName) {
        FlowableException exception = catchThrowableOfType(FlowableException.class, callable);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessageStartingWith("Error while propagating error-event for Execution[")
                .hasCauseExactlyInstanceOf(BpmnError.class);
        assertUnhandledError(exception,
                "No catching boundary event found for error with errorCode '23', neither in same process nor in parent process", elementId, elementName);
    }

    public static class AssignOtherTaskDelegate implements JavaDelegate {

        @Override
        public void execute(DelegateExecution execution) {
            CommandContextUtil.getProcessEngineConfiguration().getTaskService().setAssignee((String) execution.getVariable("otherTaskId"), "kermit");
        }
    }

    protected BpmnError unhandledErrorOf(ThrowingCallable callable) {
        BpmnError error = catchThrowableOfType(BpmnError.class, callable);
        assertThat(error).isExactlyInstanceOf(BpmnError.class);
        return error;
    }

    protected FlowableException conditionErrorOf(ThrowingCallable callable) {
        FlowableException exception = catchThrowableOfType(FlowableException.class, callable);
        assertThat(exception)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasCauseInstanceOf(BpmnError.class);
        return exception;
    }

    protected void assertUnhandledError(FlowableException error, String message, String elementId, String elementName) {
        assertThat(error.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        assertThat(error.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
            assertThat(detail.getMessage()).isEqualTo(message);
            assertLocation(detail, elementId, elementName);
        });
    }

    protected void assertLocation(FlowableFailureDetail detail, String elementId, String elementName) {
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().processDefinitionKey("errorProcess").singleResult();
        assertThat(detail.getDefinition().getId()).isEqualTo(processDefinition.getId());
        assertThat(detail.getDefinition().getKey()).isEqualTo("errorProcess");
        assertThat(detail.getDefinition().getName()).isEqualTo("Error process");
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.BPMN);
        assertThat(detail.getElement().getId()).isEqualTo(elementId);
        assertThat(detail.getElement().getName()).isEqualTo(elementName);
    }

    protected String getWaitingExecutionId(String processInstanceId) {
        return runtimeService.createExecutionQuery().processInstanceId(processInstanceId).onlyChildExecutions().activityId("serviceTask").singleResult().getId();
    }

    static Stream<Arguments> argumentsForCatchErrorThrownByFutureJavaDelegateOnServiceTaskWithErrorCode() {
        return Stream.of(
                Arguments.of("beforeExecution", "Escalated Task for before execution"),
                Arguments.of("execute", "Escalated Task for execute"),
                Arguments.of("afterExecution", "Escalated Task for after execution")
        );
    }

}

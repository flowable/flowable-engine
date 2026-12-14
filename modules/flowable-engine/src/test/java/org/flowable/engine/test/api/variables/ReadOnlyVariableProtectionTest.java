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
package org.flowable.engine.test.api.variables;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.el.DefaultExpressionManager;
import org.flowable.common.engine.impl.variable.ReservedVariableUtil;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.impl.variable.BpmnAggregatedVariableType;
import org.flowable.engine.test.Deployment;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

public class ReadOnlyVariableProtectionTest extends PluggableFlowableTestCase {

    protected static final String PARALLEL = "org/flowable/engine/test/api/variables/ReadOnlyVariableProtectionTest.parallelMultiInstance.bpmn20.xml";
    protected static final String SEQUENTIAL = "org/flowable/engine/test/api/variables/ReadOnlyVariableProtectionTest.sequentialMultiInstance.bpmn20.xml";
    protected static final String CUSTOM_INDEX = "org/flowable/engine/test/api/variables/ReadOnlyVariableProtectionTest.customIndexMultiInstance.bpmn20.xml";

    @Test
    @Deployment(resources = PARALLEL)
    void updatingParallelCompletedCounterThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        assertThatThrownBy(() -> runtimeService.setVariableLocal(root, "nrOfCompletedInstances", 3))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");

        taskService.complete(taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("approve").list().get(0).getId());
        assertThat(approveTaskCount(pi)).isEqualTo(2);
    }

    @Test
    @Deployment(resources = PARALLEL)
    void removingParallelCompletedCounterThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        assertThatThrownBy(() -> runtimeService.removeVariableLocal(root, "nrOfCompletedInstances"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = PARALLEL)
    void completingTaskWithNonLocalCounterVariableThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String taskId = taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("approve").list().get(0).getId();

        assertThatThrownBy(() -> taskService.complete(taskId, Map.of("nrOfCompletedInstances", 3)))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
        assertThat(approveTaskCount(pi)).isEqualTo(3);
    }

    @Test
    @Deployment(resources = PARALLEL)
    void bulkSetContainingReadOnlyVariableAppliesNothing() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("other", "x");
        vars.put("nrOfCompletedInstances", 3);
        assertThatThrownBy(() -> runtimeService.setVariablesLocal(root, vars))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
        assertThat(runtimeService.getVariableLocal(root, "other")).isNull();
    }

    @Test
    @Deployment(resources = PARALLEL)
    void modificationAllowanceOnlyCoversTheNamedScopeAndVariable() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        assertThatThrownBy(() -> managementService.executeCommand(commandContext -> {
            ExecutionEntity rootExecution = CommandContextUtil.getExecutionEntityManager(commandContext).findById(root);
            ReservedVariableUtil.executeReservedVariableWrite(root, "nrOfActiveInstances",
                    () -> rootExecution.setVariableLocal("nrOfCompletedInstances", 3));
            return null;
        }))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");

        assertThatThrownBy(() -> managementService.executeCommand(commandContext -> {
            ExecutionEntity rootExecution = CommandContextUtil.getExecutionEntityManager(commandContext).findById(root);
            ReservedVariableUtil.executeReservedVariableWrite(pi, "nrOfCompletedInstances",
                    () -> rootExecution.setVariableLocal("nrOfCompletedInstances", 3));
            return null;
        }))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = PARALLEL)
    void flagDisabledRestoresPreviousBehaviour() {
        withReadOnlyEnforcement(false, () -> {
            String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
            String root = multiInstanceRootId(pi);
            String child = firstApproveExecutionId(pi);

            runtimeService.setVariableLocal(root, "nrOfCompletedInstances", 3);
            runtimeService.setVariableLocal(child, "loopCounter", 9);

            assertThat(runtimeService.getVariableLocal(root, "nrOfCompletedInstances")).isEqualTo(3);
            assertThat(runtimeService.getVariableLocal(child, "loopCounter")).isEqualTo(9);
        });
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/multiinstance/MultiInstanceVariableAggregationTest.testParallelMultiInstanceUserTask.bpmn20.xml")
    void updatingAggregationOverviewThrowsAndAggregationStillCompletes() {
        String pi = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("myProcess")
                .variable("nrOfLoops", 3)
                .start().getId();

        assertThatThrownBy(() -> runtimeService.setVariable(pi, "reviews", "x"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'reviews' is read-only and cannot be modified");
        assertThatThrownBy(() -> runtimeService.removeVariable(pi, "reviews"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'reviews' is read-only and cannot be modified");

        List<Task> tasks = taskService.createTaskQuery().processInstanceId(pi).list();
        assertThat(tasks).hasSize(3);
        for (Task task : tasks) {
            taskService.setAssignee(task.getId(), "user");
            taskService.complete(task.getId());
        }

        assertThat(runtimeService.getVariableInstance(pi, "reviews").getTypeName()).isEqualTo("json");
    }

    @Test
    @Deployment(resources = SEQUENTIAL)
    void updatingSequentialCompletedCounterThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlySequential").getId();
        String root = multiInstanceRootId(pi);

        assertThatThrownBy(() -> runtimeService.setVariableLocal(root, "nrOfCompletedInstances", 2))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");

        taskService.complete(taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("approve").singleResult().getId());
        assertThat(approveTaskCount(pi)).isEqualTo(1);
        assertThat(taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("granted").count()).isZero();
    }

    @Test
    @Deployment(resources = PARALLEL)
    void updatingNrOfInstancesThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        assertThatThrownBy(() -> runtimeService.setVariableLocal(root, "nrOfInstances", 1))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfInstances' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = PARALLEL)
    void creatingCounterOnChildExecutionThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String child = firstApproveExecutionId(pi);

        assertThatThrownBy(() -> runtimeService.setVariableLocal(child, "nrOfCompletedInstances", 3))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
        assertThatThrownBy(() -> runtimeService.setVariableLocal(child, "loopCounter", 5))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'loopCounter' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = CUSTOM_INDEX)
    void customElementIndexVariableIsProtected() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyCustomIndex").getId();
        String child = firstApproveExecutionId(pi);

        assertThatThrownBy(() -> runtimeService.setVariableLocal(child, "approverIndex", 5))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'approverIndex' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = PARALLEL)
    void transientCounterOnRootThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        assertThatThrownBy(() -> managementService.executeCommand(commandContext -> {
            CommandContextUtil.getExecutionEntityManager(commandContext).findById(root).setTransientVariableLocal("nrOfCompletedInstances", 3);
            return null;
        }))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = PARALLEL)
    void addingAndDeletingMultiInstanceExecutionsStillWorks() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        String root = multiInstanceRootId(pi);

        runtimeService.addMultiInstanceExecution("approve", pi, Collections.emptyMap());
        assertThat(approveTaskCount(pi)).isEqualTo(4);
        assertThat(runtimeService.getVariableLocal(root, "nrOfInstances")).isEqualTo(4);

        runtimeService.deleteMultiInstanceExecution(firstApproveExecutionId(pi), false);
        assertThat(runtimeService.getVariableLocal(root, "nrOfInstances")).isEqualTo(3);
    }

    @Test
    @Deployment(resources = PARALLEL)
    void loopNamesOutsideMultiInstanceScopeAreWritable() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();

        runtimeService.setVariable(pi, "loopCounter", 1);
        assertThat(runtimeService.getVariableLocal(pi, "loopCounter")).isEqualTo(1);

        for (Task task : taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("approve").list()) {
            taskService.complete(task.getId());
        }
        runtimeService.setVariable(pi, "nrOfInstances", 7);
        assertThat(runtimeService.getVariable(pi, "nrOfInstances")).isEqualTo(7);
    }

    @Test
    @Deployment(resources = PARALLEL)
    void changeStateLocalVariableWithLoopNameThrows() {
        String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
        for (Task task : taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("approve").list()) {
            taskService.complete(task.getId());
        }

        assertThatThrownBy(() -> runtimeService.createChangeActivityStateBuilder().processInstanceId(pi)
                .moveActivityIdTo("granted", "approve")
                .localVariable("approve", "nrOfCompletedInstances", 3)
                .changeState())
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable 'nrOfCompletedInstances' is read-only and cannot be modified");
    }

    @Test
    @Deployment(resources = PARALLEL)
    void parallelCompletionIgnoresCounterShadowedOnChild() {
        withReadOnlyEnforcement(false, () -> {
            String pi = runtimeService.startProcessInstanceByKey("readOnlyParallel").getId();
            Task task = taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("approve").list().get(0);
            runtimeService.setVariableLocal(task.getExecutionId(), "nrOfCompletedInstances", 3);
            taskService.complete(task.getId());
            assertThat(approveTaskCount(pi)).isEqualTo(2);
            assertThat(taskService.createTaskQuery().processInstanceId(pi).taskDefinitionKey("granted").count()).isZero();
        });
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/multiinstance/MultiInstanceVariableAggregationTest.testParallelMultiInstanceUserTask.bpmn20.xml")
    void flagDisabledSkipsExpressionWritesToReadOnlyVariables() {
        withReadOnlyEnforcement(false, () -> {
            String pi = runtimeService.createProcessInstanceBuilder().processDefinitionKey("myProcess").variable("nrOfLoops", 3).start().getId();

            managementService.executeCommand(commandContext -> {
                ExecutionEntity execution = processEngineConfiguration.getExecutionEntityManager().findById(pi);
                processEngineConfiguration.getExpressionManager()
                        .createExpression("${reviews}")
                        .setValue("customReviews", execution);
                return null;
            });

            assertThat(runtimeService.getVariableInstance(pi, "reviews").getTypeName()).isEqualTo(BpmnAggregatedVariableType.TYPE_NAME);
        });
    }

    protected void withReadOnlyEnforcement(boolean enabled, Runnable test) {
        DefaultExpressionManager expressionManager = (DefaultExpressionManager) processEngineConfiguration.getExpressionManager();
        processEngineConfiguration.getVariableServiceConfiguration().setEnforceReadOnlyVariables(enabled);
        expressionManager.setEnforceReadOnlyVariables(enabled);
        try {
            test.run();
        } finally {
            processEngineConfiguration.getVariableServiceConfiguration().setEnforceReadOnlyVariables(true);
            expressionManager.setEnforceReadOnlyVariables(true);
        }
    }

    protected String firstApproveExecutionId(String processInstanceId) {
        return taskService.createTaskQuery().processInstanceId(processInstanceId).taskDefinitionKey("approve").list().get(0).getExecutionId();
    }

    protected String multiInstanceRootId(String processInstanceId) {
        return runtimeService.createVariableInstanceQuery().processInstanceId(processInstanceId).variableName("nrOfCompletedInstances")
                .singleResult().getExecutionId();
    }

    protected long approveTaskCount(String processInstanceId) {
        return taskService.createTaskQuery().processInstanceId(processInstanceId).taskDefinitionKey("approve").count();
    }
}

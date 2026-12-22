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
package org.flowable.engine.test.bpmn.async;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.impl.interceptor.CommandContext;
import org.flowable.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.flowable.engine.impl.jobexecutor.AsyncContinuationJobHandler;
import org.flowable.engine.impl.jobexecutor.ParallelMultiInstanceActivityCompletionJobHandler;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.engine.test.impl.CustomConfigurationFlowableTestCase;
import org.flowable.job.api.Job;
import org.flowable.job.service.impl.persistence.entity.JobEntity;
import org.flowable.variable.api.delegate.VariableScope;
import org.junit.jupiter.api.Test;

/**
 * The completion jobs of a parallel multi instance are exclusive, but the instance that sees that all instances are completed
 * leaves the multi instance directly in its own job. When that job is not exclusive it can run at the same time as a completion job:
 *
 * <pre>
 * Script jobs 1, 2 and 3 are done, each of them created an exclusive completion job.
 *
 *   completion job 1 (exclusive)              script job 4 (not exclusive)
 *   ----------------------------              ----------------------------
 *   load execution 1
 *            |
 *            |                                4 of 4 completed, leave directly
 *            |                                delete root execution and executions 1 to 4
 *            |                                create the user task
 *            |                                commit
 *            |
 *   load root execution: does not exist
 *   nothing to leave
 * </pre>
 */
class ParallelMultiInstanceConcurrentLeaveTest extends CustomConfigurationFlowableTestCase {

    protected ConcurrentLeaveJobHandler jobHandler;

    ParallelMultiInstanceConcurrentLeaveTest() {
        super("parallelMultiInstanceConcurrentLeaveTest");
    }

    @Override
    protected void configureConfiguration(ProcessEngineConfigurationImpl processEngineConfiguration) {
        jobHandler = new ConcurrentLeaveJobHandler();
        processEngineConfiguration.addCustomJobHandler(jobHandler);
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/async/ParallelMultiInstanceAsyncNonExclusiveTest.parallelMultiInstanceNonExclusiveJobs.bpmn20.xml")
    void multiInstanceIsLeftWhileCompletionJobIsExecuted() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("parallelScriptTask")
                .start();

        List<Job> scriptJobs = managementService.createJobQuery().handlerType(AsyncContinuationJobHandler.TYPE).list();
        assertThat(scriptJobs).hasSize(4);
        for (Job scriptJob : scriptJobs.subList(0, 3)) {
            managementService.executeJob(scriptJob.getId());
        }

        List<Job> completionJobs = managementService.createJobQuery().handlerType(ParallelMultiInstanceActivityCompletionJobHandler.TYPE).list();
        assertThat(completionJobs).hasSize(3);

        // The last script job is not exclusive, so it can leave the multi instance while a completion job is being executed
        jobHandler.concurrentLeave = () -> managementService.executeJob(scriptJobs.get(3).getId());
        assertThatThrownBy(() -> managementService.executeJob(completionJobs.get(0).getId()))
                .isInstanceOf(FlowableOptimisticLockingException.class);

        assertThat(jobHandler.concurrentLeave).isNull();
        assertThat(taskService.createTaskQuery().processInstanceId(processInstance.getId()).list()).hasSize(1);
        assertThat(managementService.createJobQuery().processInstanceId(processInstance.getId()).list()).isEmpty();
    }

    protected static class ConcurrentLeaveJobHandler extends ParallelMultiInstanceActivityCompletionJobHandler {

        protected Runnable concurrentLeave;

        @Override
        public void execute(JobEntity job, String configuration, VariableScope variableScope, CommandContext commandContext) {
            if (concurrentLeave != null) {
                // Load the execution before the multi instance is left in another transaction
                assertThat(CommandContextUtil.getExecutionEntityManager(commandContext).findById(job.getExecutionId())).isNotNull();
                CompletableFuture.runAsync(concurrentLeave).orTimeout(20, TimeUnit.SECONDS).join();
                concurrentLeave = null;
            }
            super.execute(job, configuration, variableScope, commandContext);
        }
    }
}

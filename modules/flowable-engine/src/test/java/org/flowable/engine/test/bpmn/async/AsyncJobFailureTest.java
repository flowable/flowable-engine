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
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.greaterThan;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.job.api.Job;
import org.flowable.job.service.JobServiceConfiguration;
import org.flowable.job.service.impl.asyncexecutor.AsyncExecutor;
import org.flowable.job.service.impl.asyncexecutor.FailedJobCommandFactory;
import org.junit.jupiter.api.Test;

public class AsyncJobFailureTest extends PluggableFlowableTestCase {

    @Test
    @Deployment
    public void exclusiveFailingServiceTask() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("exclusiveFailingService");

        waitForJobExecutorOnCondition(10000, 100, () -> managementService.createTimerJobQuery().count() == 1);

        Job timerJob = managementService.createTimerJobQuery().processInstanceId(processInstance.getId()).singleResult();
        assertThat(timerJob.getRetries()).isEqualTo(2);
        assertThat(timerJob.getExceptionMessage()).isEqualTo("beforeafter");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/async/AsyncJobFailureTest.exclusiveFailingServiceTask.bpmn20.xml")
    public void processInstanceLockIsClearedWhenHandlingTheFailureFails() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("exclusiveFailingService");
        AtomicInteger failedJobCommands = new AtomicInteger();

        JobServiceConfiguration jobServiceConfiguration = processEngineConfiguration.getJobServiceConfiguration();
        FailedJobCommandFactory originalFactory = jobServiceConfiguration.getFailedJobCommandFactory();
        jobServiceConfiguration.setFailedJobCommandFactory((jobId, exception) -> commandContext -> {
            failedJobCommands.incrementAndGet();
            throw new IllegalStateException("Unable to store the failure");
        });
        AsyncExecutor asyncExecutor = processEngineConfiguration.getAsyncExecutor();
        try {
            // The executor is shut down only at the end, because shutting it down clears all the locks of its owner
            asyncExecutor.start();

            // The handling of the failure throws in the executor thread on purpose
            await().dontCatchUncaughtExceptions().atMost(Duration.ofSeconds(10)).untilAtomic(failedJobCommands, greaterThan(0));
            await().dontCatchUncaughtExceptions().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(findProcessInstance(processInstance).getLockTime()).isNull());
        } finally {
            asyncExecutor.shutdown();
            jobServiceConfiguration.setFailedJobCommandFactory(originalFactory);
        }

        // The failure was not stored, so the job is still there
        assertThat(managementService.createJobQuery().processInstanceId(processInstance.getId()).count()).isEqualTo(1);
        assertThat(findProcessInstance(processInstance).getLockOwner()).isNull();
    }

    protected ExecutionEntity findProcessInstance(ProcessInstance processInstance) {
        // The query maps the lock fields, which are not mapped when finding the execution by id
        return (ExecutionEntity) runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult();
    }
}

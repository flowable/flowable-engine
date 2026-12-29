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
package org.flowable.job.service.impl.asyncexecutor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.flowable.common.engine.impl.interceptor.Command;
import org.flowable.common.engine.impl.interceptor.CommandExecutor;
import org.flowable.job.service.JobServiceConfiguration;
import org.flowable.job.service.impl.cmd.AcquireTimerJobsCmd;
import org.flowable.job.service.impl.cmd.MoveTimerJobsToExecutableJobsCmd;
import org.flowable.job.service.impl.persistence.entity.TimerJobEntity;
import org.junit.jupiter.api.Test;

class AcquireTimerJobsRunnableTest {

    @Test
    void stopWaitsForRunningTimerJobMove() throws InterruptedException {
        CountDownLatch moveStarted = new CountDownLatch(1);
        CountDownLatch finishMove = new CountDownLatch(1);

        CommandExecutor commandExecutor = mock(CommandExecutor.class);
        when(commandExecutor.execute(any(Command.class))).thenAnswer(invocation -> {
            Object command = invocation.getArgument(0);
            if (command instanceof AcquireTimerJobsCmd) {
                return Collections.singletonList(mock(TimerJobEntity.class));
            } else if (command instanceof MoveTimerJobsToExecutableJobsCmd) {
                moveStarted.countDown();
                finishMove.await(10, TimeUnit.SECONDS);
            }
            return null;
        });

        JobServiceConfiguration jobServiceConfiguration = mock(JobServiceConfiguration.class);
        when(jobServiceConfiguration.getCommandExecutor()).thenReturn(commandExecutor);
        when(jobServiceConfiguration.getEngineName()).thenReturn("test");

        AsyncExecutor asyncExecutor = mock(AsyncExecutor.class);
        when(asyncExecutor.getJobServiceConfiguration()).thenReturn(jobServiceConfiguration);
        when(asyncExecutor.getMaxTimerJobsPerAcquisition()).thenReturn(10);
        when(asyncExecutor.getDefaultTimerJobAcquireWaitTimeInMillis()).thenReturn(60_000);

        AcquireTimerJobsRunnable runnable = new AcquireTimerJobsRunnable(asyncExecutor, mock(JobManager.class), 1);
        Thread acquisitionThread = new Thread(runnable);
        acquisitionThread.start();

        try {
            assertThat(moveStarted.await(5, TimeUnit.SECONDS)).isTrue();
            runnable.stop();

            acquisitionThread.join(500);
            assertThat(acquisitionThread.isAlive()).as("acquisition thread waits for the running move").isTrue();
        } finally {
            runnable.stop();
            finishMove.countDown();
        }

        acquisitionThread.join(5000);
        assertThat(acquisitionThread.isAlive()).as("acquisition thread ends after the move").isFalse();
    }
}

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
package org.flowable.engine.test.api;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.junit.jupiter.api.Test;

class QueryOrStatementTest extends PluggableFlowableTestCase {

    @Test
    void orStatementThatIsNotUsedCorrectlyIsAClientError() {
        assertOrTwice(() -> runtimeService.createProcessInstanceQuery().or().or());
        assertEndOrWithoutOr(() -> runtimeService.createProcessInstanceQuery().endOr());
        assertOrTwice(() -> runtimeService.createExecutionQuery().or().or());
        assertEndOrWithoutOr(() -> runtimeService.createExecutionQuery().endOr());
        assertOrTwice(() -> runtimeService.createEventSubscriptionQuery().or().or());
        assertEndOrWithoutOr(() -> runtimeService.createEventSubscriptionQuery().endOr());
        assertOrTwice(() -> historyService.createHistoricProcessInstanceQuery().or().or());
        assertEndOrWithoutOr(() -> historyService.createHistoricProcessInstanceQuery().endOr());
        assertOrTwice(() -> historyService.createHistoricTaskInstanceQuery().or().or());
        assertEndOrWithoutOr(() -> historyService.createHistoricTaskInstanceQuery().endOr());
        assertOrTwice(() -> taskService.createTaskQuery().or().or());
        assertEndOrWithoutOr(() -> taskService.createTaskQuery().endOr());
        assertOrTwice(() -> managementService.createJobQuery().or().or());
        assertEndOrWithoutOr(() -> managementService.createJobQuery().endOr());
        assertOrTwice(() -> managementService.createTimerJobQuery().or().or());
        assertEndOrWithoutOr(() -> managementService.createTimerJobQuery().endOr());
        assertOrTwice(() -> managementService.createSuspendedJobQuery().or().or());
        assertEndOrWithoutOr(() -> managementService.createSuspendedJobQuery().endOr());
        assertOrTwice(() -> managementService.createDeadLetterJobQuery().or().or());
        assertEndOrWithoutOr(() -> managementService.createDeadLetterJobQuery().endOr());
        assertOrTwice(() -> managementService.createExternalWorkerJobQuery().or().or());
        assertEndOrWithoutOr(() -> managementService.createExternalWorkerJobQuery().endOr());
        assertOrTwice(() -> managementService.createHistoryJobQuery().or().or());
        assertEndOrWithoutOr(() -> managementService.createHistoryJobQuery().endOr());
    }

    protected void assertOrTwice(ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("the query is already in an or statement");
    }

    protected void assertEndOrWithoutOr(ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("endOr() can only be called after calling or()");
    }
}

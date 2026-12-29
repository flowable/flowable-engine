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
package org.flowable.common.engine.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class FlowableExceptionTest {

    @Test
    void toStringWithoutFailure() {
        assertThat(new FlowableException("Something is wrong"))
                .hasToString("org.flowable.common.engine.api.FlowableException: Something is wrong");
    }

    @Test
    void toStringHasTheFailureDetails() {
        FlowableFailureDetail scriptDetail = new FlowableFailureDetail("script-error", "total is not defined");
        scriptDetail.setLine(3);
        scriptDetail.setColumn(12);
        scriptDetail.setElement(new FlowableFailureElement("calculate", "Calculate total"));
        scriptDetail.setDefinition(new FlowableFailureDefinition("order:1:4", "order", "Order", "bpmn"));
        FlowableException exception = new FlowableIllegalStateException("Script failed");
        exception.setFailureCode("SCRIPT_FAILED");
        exception.setFailureDetails(List.of(scriptDetail, new FlowableFailureDetail("other", "Something else")));

        assertThat(exception).hasToString("""
                org.flowable.common.engine.api.FlowableIllegalStateException: Script failed [SCRIPT_FAILED]
                    - total is not defined (line 3, column 12, element 'calculate', bpmn definition 'order')
                    - Something else""");
        assertThat(exception).hasMessage("Script failed");
    }
}

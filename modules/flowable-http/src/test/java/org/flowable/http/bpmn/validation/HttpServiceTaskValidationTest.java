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
package org.flowable.http.bpmn.validation;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.flowable.http.common.impl.BaseHttpActivityDelegate.HTTP_TASK_REQUEST_METHOD_INVALID;

import java.util.HashMap;
import java.util.Map;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.engine.test.Deployment;
import org.flowable.http.bpmn.HttpServiceTaskTestCase;
import org.junit.jupiter.api.Test;

/**
 * @author Harsha Teja Kanna
 */
public class HttpServiceTaskValidationTest extends HttpServiceTaskTestCase {

    @Test
    @Deployment
    public void testInvalidProcess() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("validateProcess"))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith(HTTP_TASK_REQUEST_METHOD_INVALID + ": ")
                .hasMessageContainingAll(" for Execution[", " - activity 'httpGet'");
    }

    @Test
    @Deployment
    public void testInvalidHeaders() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("invalidHeaders"))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageContainingAll("requestHeaders are invalid for Execution[", " - definition 'invalidHeaders:1:", " - activity 'httpGet'")
                .hasMessageNotContaining("Header line");
    }

    @Test
    @Deployment
    public void testInvalidSecureHeaders() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("invalidSecureHeaders"))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageContainingAll("requestSecureHeaders are invalid for Execution[", " - definition 'invalidSecureHeaders:1:", " - activity 'httpGet'")
                .hasMessageNotContaining("Header line");
    }

    @Test
    @Deployment
    public void testInvalidFlags() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("invalidFlags"))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Expression 'Accept application/json' does not resolve to a boolean");
    }

    @Test
    @Deployment
    public void testInvalidTimeout() {
        Map<String, Object> variables = new HashMap<>();
        variables.put("requestTimeout", "invalid");

        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("invalidTimeout", variables))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Expression '${requestTimeout}' does not resolve to an integer");
    }

    @Test
    public void testInvalidUrl() {
        String deploymentId = repositoryService.createDeployment()
                .addString("process.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Examples">
                            <process id="invalidUrl">
                                <startEvent id="start"/>
                                <sequenceFlow id="flow1" sourceRef="start" targetRef="httpGet"/>
                                <serviceTask id="httpGet" flowable:type="http">
                                    <extensionElements>
                                        <flowable:field name="requestMethod" stringValue="GET"/>
                                        <flowable:field name="requestUrl" expression="${url}"/>
                                    </extensionElements>
                                </serviceTask>
                            </process>
                        </definitions>
                        """)
                .deploy()
                .getId();
        try {
            assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("invalidUrl", Map.of("url", "http://[invalid")))
                    .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                    .hasMessageStartingWith("The request URL is not valid: ${url} for Execution[")
                    .hasMessageContaining(" - activity 'httpGet'")
                    .hasMessageNotContaining("[invalid");
        } finally {
            repositoryService.deleteDeployment(deploymentId, true);
        }
    }
}

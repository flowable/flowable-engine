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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.util.HashMap;
import java.util.Map;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.AbstractEngineConfiguration;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

public class VariableNameLengthTest extends PluggableFlowableTestCase {

    protected static final String MAX_NAME = "n".repeat(255);
    protected static final String TOO_LONG_NAME = "n".repeat(256);
    protected static final String TOO_LONG_MESSAGE = "Variable name '" + MAX_NAME + "...' is longer than the maximum of 255 characters";

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void nameOfMaximumLengthIsAccepted() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");

        runtimeService.setVariable(processInstance.getId(), MAX_NAME, "v");
        assertThat(runtimeService.getVariable(processInstance.getId(), MAX_NAME)).isEqualTo("v");

        runtimeService.setVariable(processInstance.getId(), MAX_NAME, "w");
        assertThat(runtimeService.getVariable(processInstance.getId(), MAX_NAME)).isEqualTo("w");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void tooLongNameFailsWhenSet() {
        assumeThat(processEngineConfiguration.getDatabaseType())
                .withFailMessage("DB2 fails the lookup of a variable with a name longer than the column before the name is validated")
                .isNotEqualTo(AbstractEngineConfiguration.DATABASE_TYPE_DB2);
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");

        assertThatThrownBy(() -> runtimeService.setVariable(processInstance.getId(), TOO_LONG_NAME, "v"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void tooLongNameFailsAtStart() {
        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("oneTaskProcess", Map.of(TOO_LONG_NAME, 1)))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
        assertThat(runtimeService.createProcessInstanceQuery().count()).isZero();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void nullNameFailsAtStart() {
        Map<String, Object> variables = new HashMap<>();
        variables.put(null, 1);

        assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("oneTaskProcess", variables))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable name is null");
        assertThat(runtimeService.createProcessInstanceQuery().count()).isZero();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void nullAsyncNameFails() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Map<String, Object> variables = new HashMap<>();
        variables.put(null, 1);

        assertThatThrownBy(() -> runtimeService.setVariablesAsync(processInstance.getId(), variables))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable name is null");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void tooLongLocalTaskNameFails() {
        assumeThat(processEngineConfiguration.getDatabaseType())
                .withFailMessage("DB2 fails the lookup of a variable with a name longer than the column before the name is validated")
                .isNotEqualTo(AbstractEngineConfiguration.DATABASE_TYPE_DB2);
        runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Task task = taskService.createTaskQuery().singleResult();

        assertThatThrownBy(() -> taskService.setVariableLocal(task.getId(), TOO_LONG_NAME, 1))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void tooLongAsyncNameFails() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");

        assertThatThrownBy(() -> runtimeService.setVariablesAsync(processInstance.getId(), Map.of(TOO_LONG_NAME, 1)))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/oneTaskProcess.bpmn20.xml")
    public void longTransientNameIsAccepted() {
        assertThatCode(() -> runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("oneTaskProcess")
                .transientVariable("n".repeat(1000), 1)
                .start())
                .doesNotThrowAnyException();
    }

}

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
package org.flowable.engine.test.api.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.flowable.engine.form.FormProperty;
import org.flowable.engine.form.TaskFormData;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

class AditoCrossVersionFormTest extends PluggableFlowableTestCase {

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/api/form/AditoCrossVersion65.bpmn20.xml",
            "org/flowable/engine/test/api/form/AditoCrossVersion681.bpmn20.xml"})
    void deploysAndExecutesBpmnCreatedWithModeler65() {
        verifyDeployedModel("AditoCrossVersion65.bpmn20.xml", "aditoCrossVersion65");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/api/form/AditoCrossVersion65.bpmn20.xml",
            "org/flowable/engine/test/api/form/AditoCrossVersion681.bpmn20.xml"})
    void deploysAndExecutesBpmnCreatedWithModeler681() {
        verifyDeployedModel("AditoCrossVersion681.bpmn20.xml", "aditoCrossVersion681");
    }

    private void verifyDeployedModel(String resource, String processKey) {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey(processKey);
        Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();
        assertThat(task).isNotNull();

        Map<String, Object> hidden = new HashMap<>();
        hidden.put("plain", "hide");
        TaskFormData hiddenForm = formService.getTaskFormData(task.getId(), hidden);
        assertThat(hiddenForm.getFormProperties()).extracting(FormProperty::getId)
                .containsExactly("plain", "choice");

        Map<String, Object> visible = new HashMap<>();
        visible.put("plain", "show");
        TaskFormData visibleForm = formService.getTaskFormData(task.getId(), visible);
        assertThat(visibleForm.getFormProperties()).extracting(FormProperty::getId)
                .containsExactly("plain", "showLookup", "lookup", "choice");
        FormProperty lookup = visibleForm.getFormProperties().stream()
                .filter(property -> "lookup".equals(property.getId()))
                .findFirst().orElseThrow();
        assertThat(lookup.getConsumer()).isEqualTo("lookupConsumer");
        assertThat(lookup.getType().getName()).isEqualTo("lookup");

        assertThat(formService.getTaskFormFieldListeners(task.getId())).contains("plain");

        Map<String, String> variables = new HashMap<>();
        variables.put("plain", "done");
        variables.put("lookup", "value");
        variables.put("choice", "a");
        formService.submitTaskFormData(task.getId(), variables);
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult())
                .isNull();
    }
}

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
import java.util.List;
import java.util.Map;

import org.flowable.engine.form.FormProperty;
import org.flowable.engine.form.TaskFormData;
import org.flowable.engine.impl.form.LookupFormType;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

class AditoFormExtensionsTest extends PluggableFlowableTestCase {

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/form/AditoFormExtensionsTest.testVisibilityAndLookup.bpmn20.xml")
    void visibilityFiltersFormPropertiesAndLookupTypeIsAvailable() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("aditoFormExtensions");
        Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();

        TaskFormData hiddenForm = formService.getTaskFormData(task.getId());
        assertThat(hiddenForm.getFormProperties()).extracting(FormProperty::getId)
                .containsExactly("always");
        assertThat(hiddenForm.getFormProperties().get(0).getConsumer()).isEqualTo("alwaysConsumer");

        Map<String, Object> hiddenValues = new HashMap<>();
        hiddenValues.put("showExtra", "no");
        hiddenValues.put("extraValue", "hidden");
        assertThat(formService.getTaskFormData(task.getId(), hiddenValues).getFormProperties())
                .extracting(FormProperty::getId)
                .containsExactly("always");

        Map<String, Object> visibleValues = new HashMap<>();
        visibleValues.put("showExtra", "yes");
        visibleValues.put("extraValue", "visible");
        TaskFormData visibleForm = formService.getTaskFormData(task.getId(), visibleValues);
        assertThat(visibleForm.getFormProperties()).extracting(FormProperty::getId)
                .containsExactly("always", "conditionalBracket", "conditionalDot");

        FormProperty lookupProperty = visibleForm.getFormProperties().stream()
                .filter(property -> "conditionalDot".equals(property.getId()))
                .findFirst()
                .orElseThrow();
        assertThat(lookupProperty.getType().getName()).isEqualTo("lookup");
        assertThat(lookupProperty.getConsumer()).isEqualTo("lookupConsumer");
        assertThat(lookupProperty.getType()).isInstanceOf(LookupFormType.class);
        LookupFormType lookupType = (LookupFormType) lookupProperty.getType();
        assertThat(lookupType.getMimeType()).isEqualTo("text/plain");
        assertThat(lookupType.convertFormValueToModelValue("42")).isEqualTo("42");
        assertThat(lookupType.convertModelValueToFormValue("42")).isEqualTo("42");

        List<String> listeners = formService.getTaskFormFieldListeners(task.getId());
        assertThat(listeners).containsExactlyInAnyOrder("showExtra", "extraValue");
    }
}

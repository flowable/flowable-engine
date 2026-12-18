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
package org.flowable.editor.language.xml;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.FormProperty;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.editor.language.xml.util.BpmnXmlConverterTest;

class AditoFormPropertyConverterTest {

    @BpmnXmlConverterTest("aditoFormPropertyExtensions.bpmn")
    void parsesAndWritesAditoFormPropertyExtensions(BpmnModel model) {
        StartEvent startEvent = (StartEvent) model.getMainProcess().getFlowElement("start");
        assertThat(startEvent.getFormProperties()).hasSize(1);
        FormProperty startProperty = startEvent.getFormProperties().get(0);
        assertThat(startProperty.getConsumerName()).isEqualTo("startConsumer");
        assertThat(startProperty.getVisibilityExpression()).isEqualTo("${currentValues.startVisible}");

        UserTask userTask = (UserTask) model.getMainProcess().getFlowElement("userTask");
        assertThat(userTask.getFormProperties()).hasSize(2);
        FormProperty lookup = userTask.getFormProperties().get(0);
        assertThat(lookup.getType()).isEqualTo("lookup");
        assertThat(lookup.getConsumerName()).isEqualTo("lookupConsumer");
        assertThat(lookup.getVisibilityExpression()).isEqualTo("${currentValues['lookupVisible'] == true}");
        assertThat(userTask.getFormProperties().get(1).getConsumerName()).isEqualTo("plainConsumer");

        String xml = new String(new BpmnXMLConverter().convertToXML(model), StandardCharsets.UTF_8);
        assertThat(xml)
                .contains("visibilityExpression=\"${currentValues.startVisible}\"")
                .contains("consumerName=\"startConsumer\"")
                .contains("visibilityExpression=\"${currentValues['lookupVisible'] == true}\"")
                .contains("consumerName=\"lookupConsumer\"");
    }
}

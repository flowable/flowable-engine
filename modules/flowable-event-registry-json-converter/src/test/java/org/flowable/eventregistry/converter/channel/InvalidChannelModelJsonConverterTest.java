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
package org.flowable.eventregistry.converter.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

import org.flowable.eventregistry.json.converter.FlowableEventJsonException;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.InboundChannelModel;
import org.junit.jupiter.api.Test;

/**
 * @author Filip Hrisafov
 */
class InvalidChannelModelJsonConverterTest extends AbstractChannelConverterTest {

    @Test
    void unsupportedOutboundType() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/unsupportedOutboundTypeChannel.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("Not supported outbound channel model type was found custom")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-type-unsupported", "type", "unsupportedOutbound", null);
    }

    @Test
    void unsupportedInboundType() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/unsupportedInboundTypeChannel.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("Not supported inbound channel model type was found custom")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-type-unsupported", "type", "unsupportedInbound", null);
    }

    @Test
    void unsupportedTypePointsToTheWrongProperty() {
        assertUnsupportedType("\"channelType\": \"sideways\", \"type\": \"jms\"", "channelType");
        assertUnsupportedType("\"channelType\": \"sideways\", \"type\": \"custom\"", "channelType");
        assertUnsupportedType("\"type\": \"jms\"", "channelType");
        assertUnsupportedType("\"name\": \"No types\"", "channelType");
        assertUnsupportedType("\"channelType\": \"outbound\", \"type\": \"custom\"", "type");
        assertUnsupportedType("\"channelType\": \"inbound\"", "type");
    }

    protected void assertUnsupportedType(String properties, String elementId) {
        assertThatThrownBy(() -> channelConverter.convertToChannelModel("{\"key\": \"unsupported\", " + properties + "}"))
            .isInstanceOf(FlowableEventJsonException.class)
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId)
            .containsExactly("channel-type-unsupported", elementId);
    }

    @Test
    void jsonInboundChannelWithoutKeyDetection() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/jsonInboundChannelWithoutKeyDetection.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("A channel key detection value is required for the channel model with key jsonInboundWithoutKey")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-key-detection-missing", "channelEventKeyDetection", "jsonInboundWithoutKey", null);
    }

    @Test
    void jsonInboundChannelWithEmptyKeyDetection() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/jsonInboundChannelWithEmptyKeyDetection.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("The channel json key detection value was not found for the channel model with key jsonInboundWithEmptyKeyDetection."
                + " One of fixedValue, jsonField, jsonPointerExpression, delegateExpression should be set.")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-key-detection-missing", "channelEventKeyDetection", "jsonInboundWithEmptyKeyDetection", null);
    }

    @Test
    void xmlInboundChannelWithoutKeyDetection() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/xmlInboundChannelWithoutKeyDetection.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("A channel key detection value is required for the channel model with key xmlInboundWithoutKey")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-key-detection-missing", "channelEventKeyDetection", "xmlInboundWithoutKey", null);
    }

    @Test
    void xmlInboundChannelWithEmptyKeyDetection() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/xmlInboundChannelWithEmptyKeyDetection.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("The channel xml key detection value was not found for the channel model with key xmlInboundWithEmptyKeyDetection."
                + " One of fixedValue, xmlPathExpression, delegateExpression should be set.")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-key-detection-missing", "channelEventKeyDetection", "xmlInboundWithEmptyKeyDetection", null);
    }

    @Test
    void inboundChannelWithUnsupportedDeserializer() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/inboundChannelWithUnsupportedDeserializer.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("The deserializer type is not supported yml for the channel model with key ymlInbound")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-deserializer-type-unsupported", "deserializerType", "ymlInbound", null);
    }

    @Test
    void inboundChannelWithNullDeserializer() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/inboundChannelWithNullDeserializer.json");
        ChannelModel model = channelConverter.convertToChannelModel(modelJson);
        assertThat(model).isInstanceOf(InboundChannelModel.class);
        InboundChannelModel inboundChannelModel = (InboundChannelModel) model;
        assertThat(inboundChannelModel.getDeserializerType()).isNull();
    }

    @Test
    void outboundChannelWithUnsupportedSerializer() {
        String modelJson = readJsonToString("org/flowable/eventregistry/converter/channel/outboundChannelWithUnsupportedSerializer.json");
        assertThatThrownBy(() -> channelConverter.convertToChannelModel(modelJson))
            .isInstanceOf(FlowableEventJsonException.class)
            .hasMessage("The serializer type is not supported yml for the channel model with key ymlOutbound")
            .asInstanceOf(type(FlowableEventJsonException.class))
            .extracting(FlowableEventJsonException::getProblem, FlowableEventJsonException::getElementId,
                FlowableEventJsonException::getDefinitionKey, FlowableEventJsonException::getDefinitionName)
            .containsExactly("channel-serializer-type-unsupported", "serializerType", "ymlOutbound", null);
    }

}

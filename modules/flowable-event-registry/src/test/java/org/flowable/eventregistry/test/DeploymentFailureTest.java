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
package org.flowable.eventregistry.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.eventregistry.api.EventDeploymentBuilder;
import org.flowable.eventregistry.impl.parser.DefinitionParseExceptionUtil;
import org.flowable.eventregistry.json.converter.ChannelJsonConverter;
import org.flowable.eventregistry.json.converter.FlowableEventJsonException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Test for the failure information of a deployment which fails.
 */
public class DeploymentFailureTest extends AbstractFlowableEventTest {

    @AfterEach
    void clearChannelDefinitionCache() {
        // A channel is cached before it is registered, and the rollback of a deployment does not remove it from the cache
        eventEngineConfiguration.getChannelDefinitionCache().clear();
    }

    @Test
    void channelWithoutKeyDetection() {
        assertInvalidChannelModel("\"channelType\": \"inbound\", \"type\": \"jms\", \"deserializerType\": \"json\"",
                "A channel key detection value is required for the channel model with key invalidChannel",
                "channel-key-detection-missing", "channelEventKeyDetection");
    }

    @Test
    void channelWithEmptyKeyDetection() {
        assertInvalidChannelModel("\"channelType\": \"inbound\", \"type\": \"jms\", \"deserializerType\": \"xml\", \"channelEventKeyDetection\": {}",
                "The channel xml key detection value was not found for the channel model with key invalidChannel. One of fixedValue, xmlPathExpression, delegateExpression should be set.",
                "channel-key-detection-missing", "channelEventKeyDetection");
    }

    @Test
    void channelWithoutDeserializerDelegateExpression() {
        assertInvalidChannelModel("\"channelType\": \"inbound\", \"type\": \"jms\", \"deserializerType\": \"expression\"",
                "The channel deserializer delegate expression was not set for the channel model with key invalidChannel",
                "channel-deserializer-expression-missing", "deserializerDelegateExpression");
    }

    @Test
    void channelWithUnsupportedDeserializerType() {
        assertInvalidChannelModel("\"channelType\": \"inbound\", \"type\": \"jms\", \"deserializerType\": \"yml\"",
                "The deserializer type is not supported yml for the channel model with key invalidChannel",
                "channel-deserializer-type-unsupported", "deserializerType");
    }

    @Test
    void channelWithoutSerializerType() {
        assertInvalidChannelModel("\"channelType\": \"outbound\", \"type\": \"jms\"",
                "The serializer type is not supported null for the channel model with key invalidChannel",
                "channel-serializer-type-unsupported", "serializerType");
    }

    @Test
    void channelWithUnsupportedType() {
        assertInvalidChannelModel("\"channelType\": \"inbound\", \"type\": \"custom\"",
                "Not supported inbound channel model type was found custom",
                "channel-type-unsupported", "type");
    }

    @Test
    void channelWithUnsupportedChannelType() {
        assertInvalidChannelModel("\"channelType\": \"sideways\", \"type\": \"jms\"",
                "Not supported sideways channel model type was found jms",
                "channel-type-unsupported", "channelType");
    }

    @Test
    void channelJsonNotWellFormed() {
        assertInvalidJson("channel", "{\"key\": \"secret-value\" \"name\": \"x\"}",
                "Unexpected character ('\"' (code 34)): was expecting comma to separate Object entries");
        assertInvalidJson("channel", "{\"key\": \"secret-value",
                "Unexpected end-of-input: was expecting closing quote for a string value");
    }

    @Test
    void eventJsonNotWellFormed() {
        assertInvalidJson("event", "{\"key\": \"secret-value\" \"name\": \"x\"}",
                "Unexpected character ('\"' (code 34)): was expecting comma to separate Object entries");
    }

    @Test
    void truncatedJsonObjectDoesNotReturnTheSourceReference() {
        assertInvalidJson("channel", "{\"key\": \"secret-value\"",
                "Unexpected end-of-input: expected close marker for Object");
    }

    @Test
    void mismatchedJsonBracketDoesNotReturnTheSourceReference() {
        assertInvalidJson("event", "{\"key\": \"secret-value\"]",
                "Unexpected close marker ']': expected '}'");
    }

    @Test
    void sourceExcerptOfTheObjectMapperIsNotReturned() {
        JsonMapper objectMapper = JsonMapper.builder().enable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION).build();
        ChannelJsonConverter converter = new ChannelJsonConverter(() -> objectMapper);
        FlowableEventJsonException jsonException = catchThrowableOfType(FlowableEventJsonException.class,
                () -> converter.convertToChannelModel("{\"key\": \"secret-value ] )\",\n \"a\": {"));
        // The excerpt of the source is part of the Jackson message
        assertThat(((JacksonException) jsonException.getCause()).getOriginalMessage()).contains("secret-value ] )");

        FlowableException exception = DefinitionParseExceptionUtil.createParseException("channel", jsonException);

        String reason = "Unexpected end-of-input: expected close marker for Object";
        assertThat(exception).hasMessage("Error parsing channel definition JSON: " + reason);
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getMessage)
                .containsExactly(reason);
    }

    @Test
    void unrecognizedJsonTokenIsNotReturned() {
        assertInvalidJson("channel", "{\"key\": secretvalue}",
                "Unrecognized token: was expecting (JSON String, Number, Array, Object or token 'null', 'true' or 'false')");
        assertInvalidJson("event", "{\"key\": secretvalue}",
                "Unrecognized token: was expecting (JSON String, Number, Array, Object or token 'null', 'true' or 'false')");
    }

    @Test
    void channelJsonWithUnexpectedStructure() {
        assertInvalidJson("channel", "{\"channelType\": \"inbound\", \"type\": \"jms\", \"key\": {\"a\": \"secret-value\"}}",
                "The JSON does not have the expected structure");
        assertInvalidJson("channel", "{\"channelType\": \"inbound\", \"type\": \"jms\", \"channelEventKeyDetection\": \"secret-value\"}",
                "The JSON does not have the expected structure");
        assertInvalidJson("channel", "{\"channelType\": \"inbound\", \"type\": \"rabbit\", \"exclusive\": \"secret-value\"}",
                "The JSON does not have the expected structure");
    }

    @Test
    void eventJsonWithUnexpectedStructure() {
        assertInvalidJson("event", "{\"payload\": [{\"name\": \"a\", \"extensionProperties\": {\"p\": {\"a\": \"secret-value\"}}}]}",
                "The JSON does not have the expected structure");
    }

    @Test
    void channelDefinitionsWithTheSameKey() {
        assertDuplicateKeys("channel", "{\"key\": \"duplicate\", \"name\": \"Duplicate\", \"channelType\": \"outbound\", \"type\": \"jms\", \"serializerType\": \"json\"}");
    }

    @Test
    void eventDefinitionsWithTheSameKey() {
        assertDuplicateKeys("event", "{\"key\": \"duplicate\", \"name\": \"Duplicate\"}");
    }

    @Test
    void channelWithEmptyKey() {
        FlowableIllegalArgumentException exception = deployFailing(repositoryService.createDeployment()
                .addString("emptyKey.channel",
                        "{\"key\": \"\", \"name\": \"Empty key\", \"channelType\": \"outbound\", \"type\": \"jms\", \"serializerType\": \"json\"}"));

        assertThat(exception).hasMessage("No key set for channel model");
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_DEFINITION_KEY_MISSING);
        assertThat(detail.getMessage()).isEqualTo("No key set for channel model");
        assertDefinition(detail, null, "Empty key", "channel");
        assertThat(detail.getElement()).isNull();
    }

    protected void assertInvalidChannelModel(String properties, String reason, String code, String elementId) {
        FlowableIllegalArgumentException exception = deployFailing(repositoryService.createDeployment()
                .addString("invalid.channel", "{\"key\": \"invalidChannel\", \"name\": \"Invalid channel\", " + properties + "}"));

        assertThat(exception)
                .hasMessage("Error parsing channel definition JSON: " + reason)
                .hasCauseInstanceOf(FlowableEventJsonException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getCode()).isEqualTo(code);
        assertThat(detail.getMessage()).isEqualTo(reason);
        assertDefinition(detail, "invalidChannel", "Invalid channel", "channel");
        assertThat(detail.getElement().getId()).isEqualTo(elementId);
        assertThat(detail.getElement().getName()).isNull();
    }

    protected void assertInvalidJson(String definitionType, String json, String reason) {
        FlowableIllegalArgumentException exception = deployFailing(repositoryService.createDeployment()
                .addString("invalid." + definitionType, json));

        assertThat(exception)
                .hasMessage("Error parsing " + definitionType + " definition JSON: " + reason)
                .hasCauseInstanceOf(FlowableEventJsonException.class)
                .hasRootCauseInstanceOf(JacksonException.class);
        assertThat(exception.getMessage()).doesNotContain("secret");
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.DEFINITION_MALFORMED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_JSON_NOT_WELL_FORMED);
        assertThat(detail.getMessage()).isEqualTo(reason);
        assertDefinition(detail, null, null, definitionType);
        assertThat(detail.getElement()).isNull();
    }

    protected void assertDuplicateKeys(String definitionType, String json) {
        FlowableIllegalArgumentException exception = deployFailing(repositoryService.createDeployment()
                .addString("first." + definitionType, json)
                .addString("second." + definitionType, json));

        String message = "The deployment contains " + definitionType + " definitions with the same key 'duplicate', this is not allowed";
        assertThat(exception).hasMessage(message);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_DUPLICATE_DEFINITION_KEY);
        assertThat(detail.getMessage()).isEqualTo(message);
        assertDefinition(detail, "duplicate", "Duplicate", definitionType);
        assertThat(detail.getElement()).isNull();
    }

    protected FlowableIllegalArgumentException deployFailing(EventDeploymentBuilder deploymentBuilder) {
        FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class, deploymentBuilder::deploy);
        assertThat(exception).isNotNull();
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
        return exception;
    }

    protected void assertDefinition(FlowableFailureDetail detail, String key, String name, String type) {
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getKey()).isEqualTo(key);
        assertThat(detail.getDefinition().getName()).isEqualTo(name);
        assertThat(detail.getDefinition().getType()).isEqualTo(type);
    }
}

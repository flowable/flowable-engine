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
package org.flowable.eventregistry.rest.service.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.StringEntity;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.eventregistry.rest.service.BaseSpringRestTestCase;
import org.flowable.eventregistry.test.ChannelDeploymentAnnotation;
import org.flowable.eventregistry.test.EventDeploymentAnnotation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.JsonNode;

/**
 * Tests for requests with invalid input, which are the mistake of the client.
 */
public class InvalidRequestResourceTest extends BaseSpringRestTestCase {

    @ParameterizedTest
    @CsvSource({
            "event-registry-repository/event-definitions, version",
            "event-registry-repository/channel-definitions, version",
            "event-registry-repository/channel-definitions, size"
    })
    void queryParameterThatCannotBeParsed(String url, String parameter) {
        assertInvalidParameter(url, parameter);
    }

    @Test
    @EventDeploymentAnnotation(resources = "org/flowable/eventregistry/rest/service/api/repository/simpleEvent.event")
    @ChannelDeploymentAnnotation(resources = "org/flowable/eventregistry/rest/service/api/repository/simpleChannel.channel")
    void eventWithoutPayload() {
        assertThat(sendInvalid("{ \"eventDefinitionKey\": \"myEvent\", \"channelDefinitionKey\": \"myChannel\" }"))
                .isEqualTo("The eventPayload is required.");
    }

    @Test
    @EventDeploymentAnnotation(resources = "org/flowable/eventregistry/rest/service/api/repository/simpleEvent.event")
    @ChannelDeploymentAnnotation(resources = "org/flowable/eventregistry/rest/service/api/repository/jmsOutbound.channel")
    void eventForOutboundChannel() {
        assertThat(sendInvalid("{ \"eventDefinitionKey\": \"myEvent\", \"channelDefinitionKey\": \"jmsOutbound\", \"eventPayload\": {} }"))
                .isEqualTo("Channel jmsOutbound is not an inbound channel.");
    }

    @Test
    @EventDeploymentAnnotation(resources = "org/flowable/eventregistry/rest/service/api/repository/simpleEvent.event")
    void eventWithUnknownKey() {
        String eventDefinitionKey = repositoryService.createEventDefinitionQuery().singleResult().getKey();
        EventDeployment deployment = repositoryService.createDeployment()
                .addString("unknown.channel", """
                        {
                            "key": "unknownKeyChannel",
                            "channelType": "inbound",
                            "type": "expression",
                            "adapterDelegateExpression": "${testInboundEventChannelAdapter}",
                            "deserializerType": "json",
                            "channelEventKeyDetection": { "fixedValue": "unknownEvent" }
                        }
                        """)
                .deploy();
        try {
            assertThat(sendInvalid("{ \"eventDefinitionKey\": \"" + eventDefinitionKey
                    + "\", \"channelDefinitionKey\": \"unknownKeyChannel\", \"eventPayload\": {} }"))
                    .isEqualTo("No event model found for event key unknownEvent");
        } finally {
            repositoryService.deleteDeployment(deployment.getId());
        }
    }

    protected String sendInvalid(String body) {
        HttpPost request = new HttpPost(SERVER_URL_PREFIX + "event-registry-runtime/event-instances");
        request.setEntity(new StringEntity(body, StandardCharsets.UTF_8));
        return execute(request, HttpStatus.SC_BAD_REQUEST).path("exception").asString();
    }

    protected void assertInvalidParameter(String url, String parameter) {
        JsonNode response = execute(new HttpGet(SERVER_URL_PREFIX + url + "?" + parameter + "=abc"), HttpStatus.SC_BAD_REQUEST);
        assertThat(response.path("exception").asString())
                .contains("'" + parameter + "'")
                .doesNotContain("abc");
    }

    protected JsonNode execute(HttpUriRequest request, int expectedStatus) {
        CloseableHttpResponse response = executeRequest(request, expectedStatus);
        try {
            return readContent(response);
        } finally {
            closeResponse(response);
        }
    }

    protected JsonNode readContent(CloseableHttpResponse response) {
        try {
            return objectMapper.readTree(response.getEntity().getContent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

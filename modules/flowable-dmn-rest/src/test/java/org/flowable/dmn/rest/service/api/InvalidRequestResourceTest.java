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
package org.flowable.dmn.rest.service.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;

import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpUriRequest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.JsonNode;

/**
 * Tests for requests with invalid input, which are the mistake of the client.
 */
public class InvalidRequestResourceTest extends BaseSpringDmnRestTestCase {

    @ParameterizedTest
    @CsvSource({
            "dmn-repository/decisions, version",
            "dmn-repository/decision-tables, version",
            "dmn-repository/decisions, size"
    })
    void queryParameterThatCannotBeParsed(String url, String parameter) {
        assertInvalidParameter(url, parameter);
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

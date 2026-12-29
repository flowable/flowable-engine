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
package org.flowable.cmmn.rest.service.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.apache.http.HttpHeaders;
import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.StringEntity;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.api.runtime.PlanItemInstance;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.cmmn.rest.service.BaseSpringRestTestCase;
import org.flowable.cmmn.rest.service.HttpMultipartHelper;
import org.flowable.task.api.Task;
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
            "cmmn-repository/case-definitions, version",
            "cmmn-repository/case-definitions, size",
            "cmmn-runtime/tasks, priority",
            "cmmn-runtime/tasks, minimumPriority",
            "cmmn-runtime/tasks, maximumPriority",
            "cmmn-runtime/tasks, createdBefore",
            "cmmn-history/historic-task-instances, taskPriority",
            "cmmn-history/historic-task-instances, taskMinPriority",
            "cmmn-history/historic-task-instances, taskMaxPriority",
            "cmmn-history/historic-milestone-instances, reachedBefore",
            "cmmn-history/historic-milestone-instances, reachedAfter",
            "cmmn-history/historic-planitem-instances, createdBefore",
            "cmmn-history/historic-planitem-instances, createdAfter",
            "cmmn-history/historic-planitem-instances, lastAvailableBefore",
            "cmmn-history/historic-planitem-instances, lastAvailableAfter",
            "cmmn-history/historic-planitem-instances, lastEnabledBefore",
            "cmmn-history/historic-planitem-instances, lastEnabledAfter",
            "cmmn-history/historic-planitem-instances, lastDisabledBefore",
            "cmmn-history/historic-planitem-instances, lastDisabledAfter",
            "cmmn-history/historic-planitem-instances, lastStartedBefore",
            "cmmn-history/historic-planitem-instances, lastStartedAfter",
            "cmmn-history/historic-planitem-instances, lastSuspendedBefore",
            "cmmn-history/historic-planitem-instances, lastSuspendedAfter",
            "cmmn-history/historic-planitem-instances, completedBefore",
            "cmmn-history/historic-planitem-instances, completedAfter",
            "cmmn-history/historic-planitem-instances, terminatedBefore",
            "cmmn-history/historic-planitem-instances, terminatedAfter",
            "cmmn-history/historic-planitem-instances, occurredBefore",
            "cmmn-history/historic-planitem-instances, occurredAfter",
            "cmmn-history/historic-planitem-instances, exitBefore",
            "cmmn-history/historic-planitem-instances, exitAfter",
            "cmmn-history/historic-planitem-instances, endedBefore",
            "cmmn-history/historic-planitem-instances, endedAfter"
    })
    void queryParameterThatCannotBeParsed(String url, String parameter) {
        assertInvalidParameter(url, parameter);
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/rest/service/api/repository/oneHumanTaskCase.cmmn")
    void variableUpdateWithoutBodyOrName() {
        CaseInstance caseInstance = runtimeService.createCaseInstanceBuilder().caseDefinitionKey("oneHumanTaskCase").variable("test", "value").start();
        Task task = taskService.createTaskQuery().singleResult();
        taskService.setVariableLocal(task.getId(), "test", "value");
        PlanItemInstance planItemInstance = runtimeService.createPlanItemInstanceQuery().planItemInstanceStateActive().singleResult();
        runtimeService.setLocalVariable(planItemInstance.getId(), "test", "value");

        for (String url : new String[] {
                "cmmn-runtime/tasks/" + task.getId() + "/variables/test",
                "cmmn-runtime/case-instances/" + caseInstance.getId() + "/variables/test",
                "cmmn-runtime/case-instances/" + caseInstance.getId() + "/variables-async/test",
                "cmmn-runtime/plan-item-instances/" + planItemInstance.getId() + "/variables/test",
                "cmmn-runtime/plan-item-instances/" + planItemInstance.getId() + "/variables-async/test" }) {
            assertThat(sendInvalid(new HttpPut(SERVER_URL_PREFIX + url), "null")).as(url).isEqualTo("Invalid body was supplied");
            assertThat(sendInvalid(new HttpPut(SERVER_URL_PREFIX + url), "{ \"value\": 1 }")).as(url)
                    .isEqualTo("Variable name in the body should be equal to the name used in the requested URL.");
        }
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/rest/service/api/repository/oneHumanTaskCase.cmmn")
    void nullInListOfVariables() {
        CaseInstance caseInstance = runtimeService.createCaseInstanceBuilder().caseDefinitionKey("oneHumanTaskCase").start();
        Task task = taskService.createTaskQuery().singleResult();

        assertNullVariable("cmmn-runtime/tasks/" + task.getId() + "/variables", "[null]");
        assertNullVariable("cmmn-runtime/case-instances/" + caseInstance.getId() + "/variables", "[null]");
        assertNullVariable("cmmn-runtime/tasks/" + task.getId(), "{ \"action\": \"complete\", \"variables\": [null] }");
        assertNullVariable("cmmn-runtime/tasks/" + task.getId(), "{ \"action\": \"complete\", \"transientVariables\": [null] }");
        assertNullVariable("cmmn-runtime/case-instances", "{ \"caseDefinitionKey\": \"oneHumanTaskCase\", \"variables\": [null] }");
        assertNullVariable("cmmn-runtime/case-instances", "{ \"caseDefinitionKey\": \"oneHumanTaskCase\", \"transientVariables\": [null] }");
        assertNullVariable("cmmn-runtime/case-instances", "{ \"caseDefinitionKey\": \"oneHumanTaskCase\", \"startFormVariables\": [null] }");
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/rest/service/api/repository/oneHumanTaskCase.cmmn")
    void binaryVariableThatAlreadyExists() throws Exception {
        runtimeService.createCaseInstanceBuilder().caseDefinitionKey("oneHumanTaskCase").start();
        Task task = taskService.createTaskQuery().singleResult();
        taskService.setVariableLocal(task.getId(), "test", "value");
        HttpPost request = new HttpPost(SERVER_URL_PREFIX + "cmmn-runtime/tasks/" + task.getId() + "/variables");
        request.setEntity(HttpMultipartHelper.getMultiPartEntity("value", "application/octet-stream",
                new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)), Map.of("name", "test", "type", "binary")));

        CloseableHttpResponse response = executeBinaryRequest(request, HttpStatus.SC_CONFLICT);

        assertThat(readContent(response).path("exception").asString()).startsWith("Variable 'test' is already present on");
        closeResponse(response);
    }

    protected void assertNullVariable(String url, String body) {
        assertThat(sendInvalid(new HttpPost(SERVER_URL_PREFIX + url), body)).as(url + " " + body).containsIgnoringCase("variable name is required");
    }

    protected String sendInvalid(HttpEntityEnclosingRequestBase request, String body) {
        request.setEntity(new StringEntity(body, StandardCharsets.UTF_8));
        request.setHeader(HttpHeaders.CONTENT_TYPE, "application/json");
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

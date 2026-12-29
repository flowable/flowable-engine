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
package org.flowable.rest.service.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.apache.http.HttpHeaders;
import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpDelete;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.StringEntity;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.rest.service.BaseSpringRestTestCase;
import org.flowable.rest.service.HttpMultipartHelper;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.JsonNode;

/**
 * Tests for requests with invalid input, which are the mistake of the client.
 */
public class InvalidRequestResourceTest extends BaseSpringRestTestCase {

    protected static final String ONE_TASK_PROCESS = "org/flowable/rest/service/api/oneTaskProcess.bpmn20.xml";

    @ParameterizedTest
    @CsvSource({
            "repository/process-definitions, size",
            "repository/process-definitions, start",
            "repository/process-definitions, version",
            "repository/models, version",
            "runtime/process-instances, processDefinitionVersion",
            "runtime/process-instances, startedBefore",
            "runtime/tasks, priority",
            "runtime/tasks, minimumPriority",
            "runtime/tasks, maximumPriority",
            "runtime/tasks, createdBefore",
            "history/historic-process-instances, processDefinitionVersion",
            "history/historic-task-instances, taskPriority",
            "history/historic-task-instances, taskMinPriority",
            "history/historic-task-instances, taskMaxPriority",
            "history/historic-task-log-entries, from",
            "history/historic-task-log-entries, fromLogNumber",
            "history/historic-task-log-entries, toLogNumber"
    })
    void queryParameterThatCannotBeParsed(String url, String parameter) {
        assertInvalidParameter(url, parameter);
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void typedParameterThatCannotBeConverted() {
        String deploymentId = repositoryService.createDeploymentQuery().singleResult().getId();

        JsonNode response = execute(new HttpDelete(SERVER_URL_PREFIX + "repository/deployments/" + deploymentId + "?cascade=abc"), HttpStatus.SC_BAD_REQUEST);

        assertThat(response.path("exception").asString()).isEqualTo("Invalid value for parameter 'cascade'");
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void variableUpdateWithoutBodyOrName() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess", Map.of("test", "value"));
        Task task = taskService.createTaskQuery().singleResult();
        taskService.setVariableLocal(task.getId(), "test", "value");

        for (String url : new String[] {
                "runtime/tasks/" + task.getId() + "/variables/test",
                "runtime/executions/" + processInstance.getId() + "/variables/test",
                "runtime/executions/" + processInstance.getId() + "/variables-async/test",
                "runtime/process-instances/" + processInstance.getId() + "/variables/test",
                "runtime/process-instances/" + processInstance.getId() + "/variables-async/test" }) {
            assertThat(sendInvalid(new HttpPut(SERVER_URL_PREFIX + url), "null")).as(url).isEqualTo("Invalid body was supplied");
            assertThat(sendInvalid(new HttpPut(SERVER_URL_PREFIX + url), "{ \"value\": 1 }")).as(url)
                    .isEqualTo("Variable name in the body should be equal to the name used in the requested URL.");
        }
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void nullInListOfVariables() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Task task = taskService.createTaskQuery().singleResult();

        assertNullVariable("runtime/tasks/" + task.getId() + "/variables", "[null]");
        assertNullVariable("runtime/executions/" + processInstance.getId() + "/variables", "[null]");
        assertNullVariable("runtime/process-instances/" + processInstance.getId() + "/variables", "[null]");
        assertNullVariable("runtime/tasks/" + task.getId(), "{ \"action\": \"complete\", \"variables\": [null] }");
        assertNullVariable("runtime/tasks/" + task.getId(), "{ \"action\": \"complete\", \"transientVariables\": [null] }");
        assertNullVariable("runtime/process-instances", "{ \"processDefinitionKey\": \"oneTaskProcess\", \"variables\": [null] }");
        assertNullVariable("runtime/process-instances", "{ \"processDefinitionKey\": \"oneTaskProcess\", \"transientVariables\": [null] }");
        assertNullVariable("runtime/process-instances", "{ \"processDefinitionKey\": \"oneTaskProcess\", \"startFormVariables\": [null] }");
        assertNullVariable("runtime/signals", "{ \"signalName\": \"test\", \"variables\": [null] }");
    }

    @ParameterizedTest
    @CsvSource({
            "bigDecimal, big decimal",
            "bigInteger, big integer",
            "uuid, UUID"
    })
    @Deployment(resources = ONE_TASK_PROCESS)
    void variableValueThatCannotBeParsed(String type, String description) {
        runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Task task = taskService.createTaskQuery().singleResult();

        String message = sendInvalid(new HttpPost(SERVER_URL_PREFIX + "runtime/tasks/" + task.getId() + "/variables"),
                "[{ \"name\": \"amount\", \"type\": \"" + type + "\", \"value\": \"abc\" }]");

        assertThat(message).isEqualTo("The given variable value is not a " + description);
    }

    @Test
    void enginePropertyWithoutName() {
        assertThat(sendInvalid(new HttpPost(SERVER_URL_PREFIX + "management/engine-properties"), "{ \"value\": \"test\" }"))
                .isEqualTo("The name of the engine property is required");
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void changeStateWithoutActivities() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        String url = SERVER_URL_PREFIX + "runtime/process-instances/" + processInstance.getId() + "/change-state";

        assertThat(sendInvalid(new HttpPost(url), "{}"))
                .isEqualTo("Either cancelActivityIds or startActivityIds must contain exactly one activity id");
        assertThat(sendInvalid(new HttpPost(url), "{ \"cancelActivityIds\": [\"a\", \"b\"], \"startActivityIds\": [\"c\", \"d\"] }"))
                .isEqualTo("Either cancelActivityIds or startActivityIds must contain exactly one activity id");
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void binaryVariableThatAlreadyExists() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess", Map.of("test", "value"));
        Task task = taskService.createTaskQuery().singleResult();
        taskService.setVariableLocal(task.getId(), "test", "value");

        for (String url : new String[] {
                "runtime/tasks/" + task.getId() + "/variables",
                "runtime/executions/" + processInstance.getId() + "/variables" }) {
            HttpPost request = new HttpPost(SERVER_URL_PREFIX + url);
            request.setEntity(HttpMultipartHelper.getMultiPartEntity("value", "application/octet-stream",
                    new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)), Map.of("name", "test", "type", "binary")));
            CloseableHttpResponse response = executeBinaryRequest(request, HttpStatus.SC_CONFLICT);
            assertThat(readContent(response).path("exception").asString()).startsWith("Variable 'test' is already present on");
            closeResponse(response);
        }
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void operationsOnSuspendedProcessInstance() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Task task = taskService.createTaskQuery().singleResult();
        runtimeService.suspendProcessInstanceById(processInstance.getId());
        repositoryService.suspendProcessDefinitionById(processInstance.getProcessDefinitionId());

        assertConflict("runtime/tasks/" + task.getId(), "{ \"action\": \"complete\" }");
        assertConflict("runtime/tasks/" + task.getId() + "/comments", "{ \"message\": \"test\" }");
        assertConflict("runtime/process-instances", "{ \"processDefinitionKey\": \"oneTaskProcess\" }");

        HttpPost request = new HttpPost(SERVER_URL_PREFIX + "runtime/tasks/" + task.getId() + "/attachments");
        request.setEntity(HttpMultipartHelper.getMultiPartEntity("value", "application/octet-stream",
                new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)), Map.of("name", "test", "type", "binary")));
        CloseableHttpResponse response = executeBinaryRequest(request, HttpStatus.SC_CONFLICT);
        assertThat(readContent(response).path("exception").asString()).startsWith("It is not allowed to add an attachment to a suspended");
        closeResponse(response);
    }

    @Test
    @Deployment(resources = ONE_TASK_PROCESS)
    void operationsNotAllowedForRunningProcessInstance() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        String executionId = runtimeService.createExecutionQuery().activityId("theTask").singleResult().getId();

        HttpPut trigger = new HttpPut(SERVER_URL_PREFIX + "runtime/executions/" + executionId);
        trigger.setEntity(new StringEntity("{ \"action\": \"trigger\" }", StandardCharsets.UTF_8));
        assertThat(execute(trigger, HttpStatus.SC_BAD_REQUEST).path("exception").asString()).contains("cannot be triggered");

        HttpDelete deleteHistory = new HttpDelete(SERVER_URL_PREFIX + "history/historic-process-instances/" + processInstance.getId());
        assertThat(execute(deleteHistory, HttpStatus.SC_BAD_REQUEST).path("exception").asString()).startsWith("Process instance is still running");
    }

    protected void assertConflict(String url, String body) {
        HttpPost request = new HttpPost(SERVER_URL_PREFIX + url);
        request.setEntity(new StringEntity(body, StandardCharsets.UTF_8));
        assertThat(execute(request, HttpStatus.SC_CONFLICT).path("exception").asString()).contains("suspended");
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
}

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

package org.flowable.rest.service.api.runtime;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;

import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpDelete;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpPut;
import org.apache.http.entity.StringEntity;
import org.flowable.common.engine.impl.identity.Authentication;
import org.flowable.engine.impl.cmd.ChangeDeploymentTenantIdCmd;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.rest.service.BaseSpringRestTestCase;
import org.flowable.rest.service.api.RestUrls;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.javacrumbs.jsonunit.core.Option;

/**
 * Test for all REST-operations related to a single Process instance resource.
 *
 * @author Frederik Heremans
 */
public class ProcessInstanceResourceTest extends BaseSpringRestTestCase {

    /**
     * Test getting a single process instance.
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testGetProcessInstance() throws Exception {
        Authentication.setAuthenticatedUserId("testUser");
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("processOne")
                .businessKey("myBusinessKey")
                .callbackId("testCallbackId")
                .callbackType("testCallbackType")
                .referenceId("testReferenceId")
                .referenceType("testReferenceType")
                .stageInstanceId("testStageInstanceId")
                .start();
        runtimeService.updateBusinessStatus(processInstance.getId(), "myBusinessStatus");
        Authentication.setAuthenticatedUserId(null);

        String url = buildUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId());
        CloseableHttpResponse response = executeRequest(new HttpGet(url), HttpStatus.SC_OK);

        // Check resulting instance
        JsonNode responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThat(responseNode).isNotNull();
        assertThatJson(responseNode)
                .when(Option.IGNORING_EXTRA_FIELDS)
                .isEqualTo("{"
                        + "id: '" + processInstance.getId() + "',"
                        + "startTime: '${json-unit.any-string}',"
                        + "startUserId: '" + processInstance.getStartUserId() + "',"
                        + "processDefinitionName: '" + processInstance.getProcessDefinitionName() + "',"
                        + "businessKey: 'myBusinessKey',"
                        + "businessStatus: 'myBusinessStatus',"
                        + "callbackId: 'testCallbackId',"
                        + "callbackType: 'testCallbackType',"
                        + "referenceId: 'testReferenceId',"
                        + "referenceType: 'testReferenceType',"
                        + "superProcessInstanceId: null, "
                        + "propagatedStageInstanceId: 'testStageInstanceId',"
                        + "suspended: false,"
                        + "tenantId: '',"
                        + "url: '" + url + "',"
                        + "processDefinitionUrl: '" + buildUrl(RestUrls.URL_PROCESS_DEFINITION, processInstance.getProcessDefinitionId()) + "'"
                        + "}"
                );

        // Check result after tenant has been changed
        managementService.executeCommand(new ChangeDeploymentTenantIdCmd(deploymentId, "myTenant"));
        response = executeRequest(new HttpGet(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId())),
                HttpStatus.SC_OK);

        // Check resulting instance tenant id
        responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThat(responseNode).isNotNull();
        assertThat(responseNode.get("tenantId").textValue()).isEqualTo("myTenant");
    }
    
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testGetProcessInstanceWithParentInstance() throws Exception {
        Authentication.setAuthenticatedUserId("testUser");
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("processOne")
                .businessKey("myBusinessKey")
                .start();
        
        Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();
        taskService.complete(task.getId());
        
        ProcessInstance subProcessInstance = runtimeService.createProcessInstanceQuery().superProcessInstanceId(processInstance.getId()).singleResult();
        assertThat(subProcessInstance).isNotNull();
        
        ProcessDefinition subProcessDefinition = repositoryService.getProcessDefinition(subProcessInstance.getProcessDefinitionId());
        
        Authentication.setAuthenticatedUserId(null);

        String url = buildUrl(RestUrls.URL_PROCESS_INSTANCE, subProcessInstance.getId());
        CloseableHttpResponse response = executeRequest(new HttpGet(url), HttpStatus.SC_OK);

        // Check resulting instance
        JsonNode responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThat(responseNode).isNotNull();
        assertThatJson(responseNode)
                .when(Option.IGNORING_EXTRA_FIELDS)
                .isEqualTo("{"
                        + "id: '" + subProcessInstance.getId() + "',"
                        + "startTime: '${json-unit.any-string}',"
                        + "startUserId: '" + subProcessInstance.getStartUserId() + "',"
                        + "processDefinitionId: '" + subProcessInstance.getProcessDefinitionId() + "',"
                        + "processDefinitionName: '" + subProcessDefinition.getName() + "', "
                        + "businessKey: null,"
                        + "businessStatus: null,"
                        + "callbackId: null,"
                        + "callbackType: null,"
                        + "referenceId: null,"
                        + "referenceType: null,"
                        + "superProcessInstanceId: '" + processInstance.getId() + "', "
                        + "propagatedStageInstanceId: null,"
                        + "suspended: false,"
                        + "tenantId: '',"
                        + "url: '" + url + "',"
                        + "processDefinitionUrl: '" + buildUrl(RestUrls.URL_PROCESS_DEFINITION, subProcessInstance.getProcessDefinitionId()) + "'"
                        + "}"
                );
    }

    /**
     * Test getting an unexisting process instance.
     */
    @Test
    public void testGetUnexistingProcessInstance() {
        closeResponse(executeRequest(new HttpGet(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, "unexistingpi")), HttpStatus.SC_NOT_FOUND));
    }

    /**
     * Test deleting a single process instance.
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testDeleteProcessInstance() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne", "myBusinessKey");
        closeResponse(executeRequest(new HttpDelete(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId())), HttpStatus.SC_NO_CONTENT));

        // Check if process-instance is gone
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).count()).isZero();
    }

    /**
     * Test deleting an unexisting process instance.
     */
    @Test
    public void testDeleteUnexistingProcessInstance() {
        closeResponse(executeRequest(new HttpDelete(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, "unexistingpi")), HttpStatus.SC_NOT_FOUND));
    }

    /**
     * Test suspending a single process instance.
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testSuspendProcessInstance() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne", "myBusinessKey");

        ObjectNode requestNode = objectMapper.createObjectNode();
        requestNode.put("action", "suspend");

        HttpPut httpPut = new HttpPut(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId()));
        httpPut.setEntity(new StringEntity(requestNode.toString()));
        CloseableHttpResponse response = executeRequest(httpPut, HttpStatus.SC_OK);

        // Check engine id instance is suspended
        assertThat(runtimeService.createProcessInstanceQuery().suspended().processInstanceId(processInstance.getId()).count()).isEqualTo(1);

        // Check resulting instance is suspended
        JsonNode responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThat(responseNode).isNotNull();
        assertThatJson(responseNode)
                .when(Option.IGNORING_EXTRA_FIELDS)
                .isEqualTo("{"
                        + "id: '" + processInstance.getId() + "',"
                        + "suspended: true"
                        + "}");

        // Suspending again should result in conflict
        httpPut.setEntity(new StringEntity(requestNode.toString()));
        closeResponse(executeRequest(httpPut, HttpStatus.SC_CONFLICT));
    }

    /**
     * Test suspending a single process instance.
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testActivateProcessInstance() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne", "myBusinessKey");
        runtimeService.suspendProcessInstanceById(processInstance.getId());

        ObjectNode requestNode = objectMapper.createObjectNode();
        requestNode.put("action", "activate");

        HttpPut httpPut = new HttpPut(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId()));
        httpPut.setEntity(new StringEntity(requestNode.toString()));
        CloseableHttpResponse response = executeRequest(httpPut, HttpStatus.SC_OK);

        // Check engine id instance is suspended
        assertThat(runtimeService.createProcessInstanceQuery().active().processInstanceId(processInstance.getId()).count()).isEqualTo(1);

        // Check resulting instance is suspended
        JsonNode responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThat(responseNode).isNotNull();
        assertThatJson(responseNode)
                .when(Option.IGNORING_EXTRA_FIELDS)
                .isEqualTo("{"
                        + "id: '" + processInstance.getId() + "',"
                        + "suspended: false"
                        + "}");

        // Activating again should result in conflict
        httpPut.setEntity(new StringEntity(requestNode.toString()));
        closeResponse(executeRequest(httpPut, HttpStatus.SC_CONFLICT));
    }

    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testUpdateProcessInstance() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne");

        String url = SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId());
        HttpPut httpPut = new HttpPut(url);
        httpPut.setEntity(new StringEntity("{\"name\": \"name one\"}"));
        closeResponse(executeRequest(httpPut, HttpStatus.SC_OK));

        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult().getName()).isEqualTo("name one");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult().getBusinessKey()).isNull();

        httpPut = new HttpPut(url);
        httpPut.setEntity(new StringEntity("{\"businessKey\": \"key one\"}"));
        closeResponse(executeRequest(httpPut, HttpStatus.SC_OK));

        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult().getName()).isEqualTo("name one");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult().getBusinessKey()).isEqualTo("key one");

        httpPut = new HttpPut(url);
        httpPut.setEntity(new StringEntity("{\"businessKey\": \"key two\"}"));
        closeResponse(executeRequest(httpPut, HttpStatus.SC_OK));

        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult().getName()).isEqualTo("name one");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult().getBusinessKey()).isEqualTo("key two");

    }

    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testUpdateProcessInstanceProperties() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne");

        String url = SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId());
        HttpPut httpPut = new HttpPut(url);
        httpPut.setEntity(new StringEntity("{\"name\": \"updated name\", \"businessKey\": \"updated key\", \"businessStatus\": \"updated status\"}"));
        CloseableHttpResponse response = executeRequest(httpPut, HttpStatus.SC_OK);
        JsonNode responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);

        assertThat(responseNode.get("name").asText()).isEqualTo("updated name");
        assertThat(responseNode.get("businessKey").asText()).isEqualTo("updated key");
        assertThat(responseNode.get("businessStatus").asText()).isEqualTo("updated status");

        ProcessInstance updatedInstance = runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult();
        assertThat(updatedInstance.getName()).isEqualTo("updated name");
        assertThat(updatedInstance.getBusinessKey()).isEqualTo("updated key");
        assertThat(updatedInstance.getBusinessStatus()).isEqualTo("updated status");
    }

    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testClearProcessInstanceProperties() throws Exception {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("processOne")
                .name("original name")
                .businessKey("original key")
                .businessStatus("original status")
                .start();

        String url = SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId());
        HttpPut httpPut = new HttpPut(url);
        httpPut.setEntity(new StringEntity("{\"name\": \"\", \"businessKey\": \"\", \"businessStatus\": \"\"}"));
        closeResponse(executeRequest(httpPut, HttpStatus.SC_OK));

        ProcessInstance updatedInstance = runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult();
        assertThat(updatedInstance.getName()).isEmpty();
        assertThat(updatedInstance.getBusinessKey()).isEmpty();
        assertThat(updatedInstance.getBusinessStatus()).isEmpty();
    }

    /**
     * Test injecting a user task with a plain name and assignee. POST runtime/process-instances/{processInstanceId}/inject
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testInjectUserTask() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne");

        ObjectNode requestNode = objectMapper.createObjectNode();
        requestNode.put("injectionType", "task");
        requestNode.put("id", "injectedTask");
        requestNode.put("name", "Injected task");
        requestNode.put("assignee", "kermit");

        HttpPost httpPost = new HttpPost(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId()) + "/inject");
        httpPost.setEntity(new StringEntity(requestNode.toString()));
        closeResponse(executeRequest(httpPost, HttpStatus.SC_OK));

        // Injecting an activity deploys a derived process definition, which is not removed by the @Deployment cleanup
        String derivedProcessDefinitionId = runtimeService.createProcessInstanceQuery().processInstanceId(processInstance.getId()).singleResult()
                .getProcessDefinitionId();
        String derivedDeploymentId = repositoryService.getProcessDefinition(derivedProcessDefinitionId).getDeploymentId();
        try {
            Task injectedTask = taskService.createTaskQuery().processInstanceId(processInstance.getId()).taskName("Injected task").singleResult();
            assertThat(injectedTask).isNotNull();
            assertThat(injectedTask.getAssignee()).isEqualTo("kermit");
        } finally {
            repositoryService.deleteDeployment(derivedDeploymentId, true);
        }
    }

    /**
     * Test that the name and assignee of an injected user task cannot be expressions. POST runtime/process-instances/{processInstanceId}/inject
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/runtime/ProcessInstanceResourceTest.process-one.bpmn20.xml" })
    public void testInjectUserTaskWithExpressionIsRejected() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("processOne");
        String url = SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE, processInstance.getId()) + "/inject";

        ObjectNode requestNode = objectMapper.createObjectNode();
        requestNode.put("injectionType", "task");
        requestNode.put("id", "injectedTask");
        requestNode.put("name", "${''.getClass().forName('java.lang.Runtime')}");

        HttpPost httpPost = new HttpPost(url);
        httpPost.setEntity(new StringEntity(requestNode.toString()));
        CloseableHttpResponse response = executeRequest(httpPost, HttpStatus.SC_BAD_REQUEST);
        JsonNode responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThatJson(responseNode)
                .isEqualTo("{"
                        + " message: 'Bad request',"
                        + " exception: 'name must not contain an expression'"
                        + "}");

        requestNode.put("name", "Injected task");
        requestNode.put("assignee", "#{execution.getVariable('initiator')}");
        httpPost.setEntity(new StringEntity(requestNode.toString()));
        response = executeRequest(httpPost, HttpStatus.SC_BAD_REQUEST);
        responseNode = objectMapper.readTree(response.getEntity().getContent());
        closeResponse(response);
        assertThatJson(responseNode)
                .isEqualTo("{"
                        + " message: 'Bad request',"
                        + " exception: 'assignee must not contain an expression'"
                        + "}");

        assertThat(taskService.createTaskQuery().processInstanceId(processInstance.getId()).count()).isEqualTo(1);
    }
}

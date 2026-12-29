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

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.impl.util.ReflectUtil;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.ExecutionListener;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.test.Deployment;
import org.flowable.rest.service.BaseSpringRestTestCase;
import org.flowable.rest.service.HttpMultipartHelper;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Test for the failure information which is returned by the REST API.
 */
public class FailureDetailsResourceTest extends BaseSpringRestTestCase {

    protected Map<Object, Object> initialBeans;

    @BeforeEach
    void setUpFailingBean() {
        initialBeans = processEngineConfiguration.getExpressionManager().getBeans();
        processEngineConfiguration.getExpressionManager().setBeans(Map.of("failingBean", new FailingBean()));
    }

    @AfterEach
    void restoreBeans() {
        processEngineConfiguration.getExpressionManager().setBeans(initialBeans);
    }

    @Test
    @Deployment
    public void failureDetailsAreReturnedForClientError() throws Exception {
        runtimeService.startProcessInstanceByKey("reviewProcess");
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        JsonNode response = completeTask(HttpStatus.SC_BAD_REQUEST);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: '${json-unit.any-string}',"
                        + "  failureCode: 'EXPRESSION_FAILED',"
                        + "  failureDetails: [{"
                        + "    code: 'expression-unknown-property',"
                        + "    message: '${json-unit.any-string}',"
                        + "    definition: { id: '" + processDefinition.getId() + "', key: 'reviewProcess', name: 'Review process', type: 'bpmn' },"
                        + "    element: { id: 'review', name: 'Review' }"
                        + "  }]"
                        + "}");
    }

    @Test
    @Deployment
    public void failureDetailsAreNotReturnedForInternalServerError() throws Exception {
        runtimeService.startProcessInstanceByKey("reviewProcess");

        JsonNode response = completeTask(HttpStatus.SC_INTERNAL_SERVER_ERROR);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Internal server error',"
                        + "  exception: '${json-unit.any-string}'"
                        + "}");
    }

    @Test
    @Deployment
    public void unhandledBusinessErrorHasTheOriginalMessageAndLocation() throws Exception {
        runtimeService.startProcessInstanceByKey("reviewProcess");
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        JsonNode response = completeTask(HttpStatus.SC_BAD_REQUEST);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Business error',"
                        + "  exception: 'Customer not found',"
                        + "  errorCode: 'customerNotFound',"
                        + "  failureCode: 'BUSINESS_ERROR_UNHANDLED',"
                        + "  failureDetails: [{"
                        + "    code: 'business-error-unhandled',"
                        + "    message: 'Customer not found',"
                        + "    definition: { id: '" + processDefinition.getId() + "', key: 'reviewProcess', name: 'Review process', type: 'bpmn' },"
                        + "    element: { id: 'findCustomer', name: 'Find customer' }"
                        + "  }]"
                        + "}");
    }

    @Test
    @Deployment
    public void businessErrorOfConditionHasTheErrorCodeAndLocation() throws Exception {
        runtimeService.startProcessInstanceByKey("reviewProcess");
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        JsonNode response = completeTask(HttpStatus.SC_BAD_REQUEST);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Business error',"
                        + "  exception: 'Customer not found',"
                        + "  errorCode: 'customerNotFound',"
                        + "  failureCode: 'BUSINESS_ERROR_UNHANDLED',"
                        + "  failureDetails: [{"
                        + "    code: 'business-error-unhandled',"
                        + "    message: 'Customer not found',"
                        + "    definition: { id: '" + processDefinition.getId() + "', key: 'reviewProcess', name: 'Review process', type: 'bpmn' },"
                        + "    element: { id: 'customerFlow', name: 'Customer known' }"
                        + "  }]"
                        + "}");
    }

    @Test
    @Deployment
    public void failureOfCodeCalledByScriptIsReturned() throws Exception {
        runtimeService.startProcessInstanceByKey("reviewProcess");
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        JsonNode response = completeTask(HttpStatus.SC_BAD_REQUEST);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: 'IBAN missing',"
                        + "  failureCode: 'SCRIPT_FAILED',"
                        + "  failureDetails: [{"
                        + "    code: 'script-invocation-failed',"
                        + "    message: 'IBAN missing',"
                        + "    definition: { id: '" + processDefinition.getId() + "', key: 'reviewProcess', name: 'Review process', type: 'bpmn' },"
                        + "    element: { id: 'checkIban', name: 'Check IBAN' }"
                        + "  }]"
                        + "}");
    }

    @Test
    @Deployment
    public void notFoundOfTheStartedProcessIsReturned() throws Exception {
        ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery().singleResult();

        JsonNode response = startProcess("reviewProcess", HttpStatus.SC_NOT_FOUND);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Not found',"
                        + "  exception: 'Order 42 does not exist',"
                        + "  failureCode: 'SCRIPT_FAILED',"
                        + "  failureDetails: [{"
                        + "    code: 'script-invocation-failed',"
                        + "    message: 'Order 42 does not exist',"
                        + "    definition: { id: '" + processDefinition.getId() + "', key: 'reviewProcess', name: 'Review process', type: 'bpmn' },"
                        + "    element: { id: 'loadOrder', name: 'Load order' }"
                        + "  }]"
                        + "}");
    }

    @Test
    public void unknownProcessDefinitionIsABadRequest() throws Exception {
        JsonNode response = startProcess("unknownProcess", HttpStatus.SC_BAD_REQUEST);

        assertThatJson(response)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: '${json-unit.any-string}'"
                        + "}");
    }

    @Test
    public void validationErrorsOfADeploymentAreReturned() throws Exception {
        HttpPost httpPost = new HttpPost(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_DEPLOYMENT_COLLECTION));
        httpPost.setEntity(HttpMultipartHelper.getMultiPartEntity("invalidProcess.bpmn20.xml", "application/xml",
                ReflectUtil.getResourceAsStream("org/flowable/rest/service/api/FailureDetailsResourceTest.deploymentValidationErrors.bpmn20.xml"), null));
        CloseableHttpResponse response = executeBinaryRequest(httpPost, HttpStatus.SC_BAD_REQUEST);
        JsonNode responseNode = readContent(response);
        closeResponse(response);

        assertThatJson(responseNode)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: '${json-unit.any-string}',"
                        + "  failureCode: 'VALIDATION_FAILED',"
                        + "  failureDetails: [{"
                        + "    code: 'flowable-servicetask-missing-implementation',"
                        + "    message: '${json-unit.any-string}',"
                        + "    definition: { key: 'invalidProcess', name: 'Invalid process', type: 'bpmn' },"
                        + "    element: { id: 'firstTask', name: 'First task' }"
                        + "  }, {"
                        + "    code: 'flowable-servicetask-missing-implementation',"
                        + "    message: '${json-unit.any-string}',"
                        + "    definition: { key: 'invalidProcess', name: 'Invalid process', type: 'bpmn' },"
                        + "    element: { id: 'secondTask', name: 'Second task' }"
                        + "  }]"
                        + "}");
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @Test
    public void schemaErrorsOfADeploymentAreReturned() throws Exception {
        HttpPost httpPost = new HttpPost(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_DEPLOYMENT_COLLECTION));
        httpPost.setEntity(HttpMultipartHelper.getMultiPartEntity("invalidProcess.bpmn20.xml", "application/xml",
                ReflectUtil.getResourceAsStream("org/flowable/rest/service/api/FailureDetailsResourceTest.deploymentSchemaErrors.bpmn20.xml"), null));
        CloseableHttpResponse response = executeBinaryRequest(httpPost, HttpStatus.SC_BAD_REQUEST);
        JsonNode responseNode = readContent(response);
        closeResponse(response);

        assertThatJson(responseNode)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: '${json-unit.any-string}',"
                        + "  failureCode: 'DEFINITION_MALFORMED',"
                        + "  failureDetails: [{"
                        + "    code: 'cvc-complex-type.2.4.a',"
                        + "    message: '${json-unit.any-string}',"
                        + "    definition: { key: 'invalidProcess', name: 'Invalid process', type: 'bpmn' },"
                        + "    element: { id: 'start', name: 'Start' }"
                        + "  }, {"
                        + "    code: 'cvc-complex-type.2.4.a',"
                        + "    message: '${json-unit.any-string}',"
                        + "    definition: { key: 'invalidProcess', name: 'Invalid process', type: 'bpmn' }"
                        + "  }]"
                        + "}");
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    protected JsonNode startProcess(String processDefinitionKey, int expectedStatusCode) throws Exception {
        ObjectNode requestNode = objectMapper.createObjectNode();
        requestNode.put("processDefinitionKey", processDefinitionKey);

        HttpPost httpPost = new HttpPost(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_PROCESS_INSTANCE_COLLECTION));
        httpPost.setEntity(new StringEntity(requestNode.toString()));
        CloseableHttpResponse response = executeRequest(httpPost, expectedStatusCode);
        JsonNode responseNode = readContent(response);
        closeResponse(response);
        return responseNode;
    }

    protected JsonNode completeTask(int expectedStatusCode) throws Exception {
        Task task = taskService.createTaskQuery().singleResult();
        ObjectNode requestNode = objectMapper.createObjectNode();
        requestNode.put("action", "complete");

        HttpPost httpPost = new HttpPost(SERVER_URL_PREFIX + RestUrls.createRelativeResourceUrl(RestUrls.URL_TASK, task.getId()));
        httpPost.setEntity(new StringEntity(requestNode.toString()));
        CloseableHttpResponse response = executeRequest(httpPost, expectedStatusCode);
        JsonNode responseNode = readContent(response);
        closeResponse(response);
        return responseNode;
    }

    /**
     * Scripts cannot access the beans of the expression manager.
     */
    public static class FailingBeanListener implements ExecutionListener {

        @Override
        public void notify(DelegateExecution execution) {
            execution.setTransientVariable("failingBean", new FailingBean());
        }
    }

    public static class FailingBean {

        public void fail() {
            throw new IllegalStateException("Cannot review");
        }

        public void checkIban() {
            throw new FlowableIllegalArgumentException("IBAN missing");
        }

        public void loadOrder() {
            throw new FlowableObjectNotFoundException("Order 42 does not exist");
        }

        public void findCustomer() {
            throw new BpmnError("customerNotFound", "Customer not found");
        }
    }
}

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

package org.flowable.rest.service.api.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.http.HttpStatus;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.impl.cmd.ChangeDeploymentTenantIdCmd;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.rest.service.BaseSpringRestTestCase;
import org.flowable.rest.service.api.RestUrls;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

/**
 * Test for REST-operation related to the historic activity instance query resource.
 * 
 * @author Tijs Rademakers
 */
public class HistoricActivityInstanceCollectionResourceTest extends BaseSpringRestTestCase {

    /**
     * Test querying historic activity instance. GET history/historic-activity-instances
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/twoTaskProcess.bpmn20.xml" })
    public void testQueryActivityInstances() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();
        taskService.complete(task.getId());

        // Set tenant on deployment
        managementService.executeCommand(new ChangeDeploymentTenantIdCmd(deploymentId, "myTenant"));

        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKeyAndTenantId("oneTaskProcess", "myTenant");

        String url = RestUrls.createRelativeResourceUrl(RestUrls.URL_HISTORIC_ACTIVITY_INSTANCES);

        assertResultsPresentInDataResponse(url + "?activityId=processTask", 2, "processTask");

        assertResultsPresentInDataResponse(url + "?activityId=processTask&finished=true", 1, "processTask");

        assertResultsPresentInDataResponse(url + "?activityId=processTask&finished=false", 1, "processTask");

        assertResultsPresentInDataResponse(url + "?activityId=processTask2", 1, "processTask2");

        assertResultsPresentInDataResponse(url + "?activityId=processTask3", 0);

        assertResultsPresentInDataResponse(url + "?activityName=Process%20task", 2, "processTask");

        assertResultsPresentInDataResponse(url + "?activityName=Process%20task2", 1, "processTask2");

        assertResultsPresentInDataResponse(url + "?activityName=Process%20task3", 0);

        assertResultsPresentInDataResponse(url + "?activityType=userTask", 3, "processTask", "processTask2");

        assertResultsPresentInDataResponse(url + "?activityType=startEvent", 2, "theStart");

        assertResultsPresentInDataResponse(url + "?activityType=receiveTask", 0);

        assertResultsPresentInDataResponse(url + "?processInstanceId=" + processInstance.getId(), 5, "theStart", "flow1", "processTask", "flow2", "processTask2");

        assertResultsPresentInDataResponse(url + "?processInstanceId=" + processInstance2.getId(), 3, "theStart", "flow1", "processTask");

        assertResultsPresentInDataResponse(url + "?processInstanceIds=someId," + processInstance.getId(), 5, "theStart", "flow1", "processTask", "flow2", "processTask2");

        assertResultsPresentInDataResponse(url + "?processDefinitionId=" + processInstance.getProcessDefinitionId(), 8,
            "theStart", "flow1",  "processTask", "flow2", "processTask2");

        assertResultsPresentInDataResponse(url + "?taskAssignee=kermit", 2, "processTask");

        assertResultsPresentInDataResponse(url + "?taskAssignee=fozzie", 1, "processTask2");

        assertResultsPresentInDataResponse(url + "?taskAssignee=fozzie2", 0);

        // Without tenant ID, only activities for processinstance1
        assertResultsPresentInDataResponse(url + "?withoutTenantId=true", 5);

        // Tenant id
        assertResultsPresentInDataResponse(url + "?tenantId=myTenant", 3, "theStart", "flow1", "processTask");
        assertResultsPresentInDataResponse(url + "?tenantId=anotherTenant");

        // Tenant id like
        assertResultsPresentInDataResponse(url + "?tenantIdLike=" + encode("%enant"), 3, "theStart", "flow1", "processTask");
        assertResultsPresentInDataResponse(url + "?tenantIdLike=anotherTenant");
    }

    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/calledProcess.bpmn20.xml",
            "org/flowable/rest/service/api/testCallSimpleSubProcess.bpmn20.xml" })
    public void testQueryByCalledProcessInstanceIds() throws IOException {

        runtimeService.startProcessInstanceByKey("callSimpleSubProcess");

        String url = RestUrls.createRelativeResourceUrl(RestUrls.URL_HISTORIC_ACTIVITY_INSTANCES);
        HistoricProcessInstance calledProcess = historyService.createHistoricProcessInstanceQuery()
                .processDefinitionKey("calledProcess")
                .singleResult();

        assertResultsPresentInDataResponse(url + "?calledProcessInstanceIds=someOtherId," + calledProcess.getId(), 1, "callSubProcess");
    }

    /**
     * The transaction order allows to order historic activity instances that started at the same time.
     */
    @Test
    @Deployment(resources = { "org/flowable/rest/service/api/twoTaskProcess.bpmn20.xml" })
    public void testTransactionOrder() throws Exception {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("oneTaskProcess");
        Task task = taskService.createTaskQuery().processInstanceId(processInstance.getId()).singleResult();
        taskService.complete(task.getId());

        String url = RestUrls.createRelativeResourceUrl(RestUrls.URL_HISTORIC_ACTIVITY_INSTANCES) + "?processInstanceId=" + processInstance.getId();
        CloseableHttpResponse response = executeRequest(new HttpGet(SERVER_URL_PREFIX + url), HttpStatus.SC_OK);
        JsonNode dataNode = objectMapper.readTree(response.getEntity().getContent()).get("data");
        closeResponse(response);

        assertThat(dataNode)
                .extracting(node -> node.path("activityId").asString(), node -> node.path("transactionOrder").asInt(-1))
                .containsExactlyInAnyOrder(
                        // started by starting the process instance
                        tuple("theStart", 1),
                        tuple("flow1", 2),
                        tuple("processTask", 3),
                        // started by completing the task
                        tuple("flow2", 1),
                        tuple("processTask2", 2)
                );
    }

    protected void assertResultsPresentInDataResponse(String url, int numberOfResultsExpected, String... expectedActivityIds)
            throws IOException {
        // Do the actual call
        CloseableHttpResponse response = executeRequest(new HttpGet(SERVER_URL_PREFIX + url), HttpStatus.SC_OK);
        JsonNode dataNode = objectMapper.readTree(response.getEntity().getContent()).get("data");
        closeResponse(response);
        assertThat(dataNode).hasSize(numberOfResultsExpected);

        // Check presence of ID's
        if (expectedActivityIds != null) {
            List<String> toBeFound = new ArrayList<>(Arrays.asList(expectedActivityIds));
            for (JsonNode jsonNode : dataNode) {
                String activityId = jsonNode.get("activityId").stringValue();
                toBeFound.remove(activityId);
            }
            assertThat(toBeFound).as("Not all entries have been found in result, missing: " + StringUtils.join(toBeFound, ", ")).isEmpty();
        }
    }
}

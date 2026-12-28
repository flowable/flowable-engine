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

package org.flowable.engine.test.api.mgmt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.interceptor.Command;
import org.flowable.common.engine.impl.interceptor.CommandContext;
import org.flowable.common.engine.impl.interceptor.CommandExecutor;
import org.flowable.engine.impl.jobexecutor.ExternalWorkerTaskCompleteJobHandler;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.identitylink.api.IdentityLinkType;
import org.flowable.job.api.AcquiredExternalWorkerJob;
import org.flowable.job.api.ExternalWorkerJob;
import org.flowable.job.api.ExternalWorkerJobQuery;
import org.flowable.job.api.Job;
import org.flowable.job.api.JobInfo;
import org.flowable.job.service.JobService;
import org.flowable.job.service.impl.persistence.entity.ExternalWorkerJobEntity;
import org.flowable.job.service.impl.persistence.entity.ExternalWorkerJobEntityManager;
import org.junit.jupiter.api.Test;

/**
 * @author Filip Hrisafov
 */
public class ExternalWorkerJobQueryTest extends PluggableFlowableTestCase {

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByNoCriteria() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery();
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder", "externalCustomer1");

        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance.getId());
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByProcessInstanceId() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().processInstanceId(processInstance1.getId());
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance1.getId());

        query = managementService.createExternalWorkerJobQuery().processInstanceId(processInstance2.getId());
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance2.getId());

        query = managementService.createExternalWorkerJobQuery().processInstanceId("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
        assertThat(query.singleResult()).isNull();
    }
    
    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryWithoutProcessInstanceId() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().withoutProcessInstanceId();
        assertThat(query.count()).isEqualTo(0);
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByProcessDefinitionId() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().processDefinitionId(processInstance1.getProcessDefinitionId());
        assertThat(query.count()).isEqualTo(4);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance1.getId(), processInstance2.getId());

        query = managementService.createExternalWorkerJobQuery().processDefinitionId("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
        assertThat(query.singleResult()).isNull();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByProcessDefinitionKey() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().processDefinitionKey(processInstance1.getProcessDefinitionKey());
        assertThat(query.count()).isEqualTo(4);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance1.getId(), processInstance2.getId());

        query = managementService.createExternalWorkerJobQuery().processDefinitionKey("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
        assertThat(query.singleResult()).isNull();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByExecutionId() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        Execution orderExecution = runtimeService.createExecutionQuery().activityId("externalOrder").singleResult();
        assertThat(orderExecution).isNotNull();
        Execution customerExecution = runtimeService.createExecutionQuery().activityId("externalCustomer1").singleResult();
        assertThat(customerExecution).isNotNull();

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().executionId(orderExecution.getId());
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder");
        assertThat(query.singleResult()).isNotNull();

        query = managementService.createExternalWorkerJobQuery().executionId(customerExecution.getId());
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalCustomer1");
        assertThat(query.singleResult()).isNotNull();

        query = managementService.createExternalWorkerJobQuery().executionId("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
        assertThat(query.singleResult()).isNull();
    }
    
    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryWithoutScopeId() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().withoutScopeId();
        assertThat(query.count()).isEqualTo(4);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance1.getId(), processInstance2.getId());

        query = managementService.createExternalWorkerJobQuery().withoutScopeId().processInstanceId(processInstance2.getId());
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance2.getId());
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByElementId() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().elementId("externalOrder");
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsExactlyInAnyOrder(processInstance1.getId(), processInstance2.getId());

        query = managementService.createExternalWorkerJobQuery().elementId("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();

    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByElementIds() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        // both element ids -> all four jobs (two per instance)
        assertThat(managementService.createExternalWorkerJobQuery()
                .elementIds(List.of("externalOrder", "externalCustomer1")).count()).isEqualTo(4);

        // single element id -> one per instance
        assertThat(managementService.createExternalWorkerJobQuery()
                .elementIds(List.of("externalOrder")).list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsExactlyInAnyOrder(processInstance1.getId(), processInstance2.getId());

        assertThat(managementService.createExternalWorkerJobQuery()
                .elementIds(List.of("invalid")).count()).isZero();

        // empty collection is ignored (the filter is not applied)
        assertThat(managementService.createExternalWorkerJobQuery()
                .elementIds(Collections.emptyList()).count())
                .isEqualTo(managementService.createExternalWorkerJobQuery().count());

        assertThatThrownBy(() -> managementService.createExternalWorkerJobQuery().elementIds(null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class);
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testOrQueryByElementIds() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        // AND (processInstanceId) + OR (elementIds): only processInstance1's two jobs
        List<ExternalWorkerJob> jobs = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .or()
                    .elementIds(List.of("externalOrder", "externalCustomer1"))
                .endOr()
                .list();
        assertThat(jobs).hasSize(2);
        assertThat(jobs).extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance1.getId());

        // OR (jobId OR elementIds): orderJob1 by id, plus every "externalCustomer1" job by element
        ExternalWorkerJob orderJob1 = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .elementId("externalOrder")
                .singleResult();
        jobs = managementService.createExternalWorkerJobQuery()
                .or()
                    .jobId(orderJob1.getId())
                    .elementIds(List.of("externalCustomer1"))
                .endOr()
                .list();
        assertThat(jobs).extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder", "externalCustomer1", "externalCustomer1");
        assertThat(jobs).extracting(ExternalWorkerJob::getProcessInstanceId)
                .contains(processInstance1.getId(), processInstance2.getId());
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByProcessInstanceIds() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance3 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        // two jobs per instance
        assertThat(managementService.createExternalWorkerJobQuery()
                .processInstanceIds(List.of(processInstance1.getId(), processInstance2.getId())).list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsExactlyInAnyOrder(processInstance1.getId(), processInstance1.getId(), processInstance2.getId(), processInstance2.getId());

        assertThat(managementService.createExternalWorkerJobQuery()
                .processInstanceIds(List.of("invalid")).count()).isZero();

        // processInstanceIds OR processInstanceId inside an or()
        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .processInstanceIds(List.of(processInstance1.getId()))
                    .processInstanceId(processInstance3.getId())
                .endOr()
                .list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsOnly(processInstance1.getId(), processInstance3.getId())
                .hasSize(4);

        // empty collection is ignored (the filter is not applied)
        assertThat(managementService.createExternalWorkerJobQuery()
                .processInstanceIds(Collections.emptyList()).count())
                .isEqualTo(6);

        assertThatThrownBy(() -> managementService.createExternalWorkerJobQuery().processInstanceIds(null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class);
    }

    @Test
    public void testQueryByScopeIds() {
        // covers the SCOPE_ID_ block of ExternalWorkerJob.xml, which the elementIds tests do not exercise
        ExternalWorkerJobEntity job1 = createExternalWorkerJobWithScope("agent", "scope1", "element1");
        ExternalWorkerJobEntity job2 = createExternalWorkerJobWithScope("agent", null, "element2");

        assertThat(managementService.createExternalWorkerJobQuery().scopeIds(List.of("scope1")).count()).isEqualTo(1);
        assertThat(managementService.createExternalWorkerJobQuery().scopeIds(List.of("scope1", "scope2")).count()).isEqualTo(1);
        assertThat(managementService.createExternalWorkerJobQuery().scopeIds(List.of("unknown")).count()).isZero();

        // scopeIds OR elementIds inside an or()
        assertThat(managementService.createExternalWorkerJobQuery().or()
                .scopeIds(List.of("scope1"))
                .elementIds(List.of("element2"))
                .endOr().list())
                .extracting(Job::getId)
                .containsExactlyInAnyOrder(job1.getId(), job2.getId());

        // empty collection is ignored (the filter is not applied)
        assertThat(managementService.createExternalWorkerJobQuery().scopeIds(new ArrayList<>()).count())
                .isEqualTo(managementService.createExternalWorkerJobQuery().count());

        assertThatThrownBy(() -> managementService.createExternalWorkerJobQuery().scopeIds(null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class);

        managementService.executeCommand(commandContext -> {
            ExternalWorkerJobEntityManager externalWorkerJobEntityManager = CommandContextUtil.getProcessEngineConfiguration(commandContext)
                    .getJobServiceConfiguration().getExternalWorkerJobEntityManager();
            externalWorkerJobEntityManager.delete(job1.getId());
            externalWorkerJobEntityManager.delete(job2.getId());
            return null;
        });
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByElementName() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().elementName("Customer Service");
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getProcessInstanceId)
                .containsExactlyInAnyOrder(processInstance1.getId(), processInstance2.getId());

        query = managementService.createExternalWorkerJobQuery().elementName("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByHandlerType() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().handlerType(ExternalWorkerTaskCompleteJobHandler.TYPE);
        assertThat(query.count()).isEqualTo(2);
        assertThat(query.list()).hasSize(2);

        query = managementService.createExternalWorkerJobQuery().handlerType("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
    }

    @Test
    public void testQueryByHandlerTypes() {

        List<String> testTypes = new ArrayList<>();
        createExternalWorkerJobWithHandlerType("Type1");
        createExternalWorkerJobWithHandlerType("Type2");

        assertThat(managementService.createExternalWorkerJobQuery().handlerType("Type1").singleResult()).isNotNull();
        assertThat(managementService.createExternalWorkerJobQuery().handlerType("Type2").singleResult()).isNotNull();

        testTypes.add("TestType");
        assertThat(managementService.createExternalWorkerJobQuery().handlerTypes(testTypes).singleResult()).isNull();

        testTypes.add("Type1");
        assertThat(managementService.createExternalWorkerJobQuery().handlerTypes(testTypes).count()).isEqualTo(1);
        assertThat(managementService.createExternalWorkerJobQuery().handlerTypes(testTypes).singleResult().getJobHandlerType()).isEqualTo("Type1");

        testTypes.add("Type2");
        assertThat(managementService.createExternalWorkerJobQuery().handlerTypes(testTypes).count()).isEqualTo(2);
        assertThat(managementService.createExternalWorkerJobQuery().handlerTypes(testTypes).list())
                .extracting(JobInfo::getJobHandlerType)
                .containsExactlyInAnyOrder("Type1", "Type2");

        managementService.deleteExternalWorkerJob(managementService.createExternalWorkerJobQuery().handlerType("Type1").singleResult().getId());
        managementService.deleteExternalWorkerJob(managementService.createExternalWorkerJobQuery().handlerType("Type2").singleResult().getId());
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByException() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        List<AcquiredExternalWorkerJob> acquiredJobs = managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker");

        managementService.createExternalWorkerJobFailureBuilder(acquiredJobs.get(0).getId(), "testWorker")
                .errorMessage("Error message")
                .errorDetails("Error details")
                .fail();

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().withException();
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder");

        ExternalWorkerJob job = query.singleResult();

        assertThat(job).isNotNull();
        assertThat(job.getExceptionMessage()).isEqualTo("Error message");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByExceptionMessage() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        List<AcquiredExternalWorkerJob> acquiredJobs = managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker");

        managementService.createExternalWorkerJobFailureBuilder(acquiredJobs.get(0).getId(), "testWorker")
                .errorMessage("Error message")
                .errorDetails("Error details")
                .fail();

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().exceptionMessage("Error message");
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder");

        ExternalWorkerJob job = query.singleResult();

        assertThat(job).isNotNull();
        assertThat(job.getExceptionMessage()).isEqualTo("Error message");

        query = managementService.createExternalWorkerJobQuery().exceptionMessage("Error");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
        assertThat(query.singleResult()).isNull();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByLockedAndUnlocked() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().locked();
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder");

        ExternalWorkerJob job = query.singleResult();

        assertThat(job).isNotNull();
        assertThat(job.getLockOwner()).isEqualTo("testWorker");
        assertThat(job.getLockExpirationTime()).isNotNull();

        query = managementService.createExternalWorkerJobQuery().unlocked();
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalCustomer1");

        job = query.singleResult();

        assertThat(job).isNotNull();
        assertThat(job.getLockOwner()).isNull();
        assertThat(job.getLockExpirationTime()).isNull();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByLockOwner() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker1");

        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("customerService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker2");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().lockOwner("testWorker1");
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder");

        ExternalWorkerJob job = query.singleResult();

        assertThat(job).isNotNull();
        assertThat(job.getLockOwner()).isEqualTo("testWorker1");
        assertThat(job.getLockExpirationTime()).isNotNull();

        query = managementService.createExternalWorkerJobQuery().lockOwner("testWorker2");
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalCustomer1");

        job = query.singleResult();

        assertThat(job).isNotNull();
        assertThat(job.getLockOwner()).isEqualTo("testWorker2");
        assertThat(job.getLockExpirationTime()).isNotNull();

        query = managementService.createExternalWorkerJobQuery().lockOwner("invalid");
        assertThat(query.count()).isZero();
        assertThat(query.list()).isEmpty();
        assertThat(query.singleResult()).isNull();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testQueryByCorrelationId() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ExternalWorkerJob workerJob = managementService.createExternalWorkerJobQuery().elementId("externalCustomer1").singleResult();
        assertThat(workerJob).isNotNull();
        assertThat(workerJob.getCorrelationId()).isNotNull();

        ExternalWorkerJob job = managementService.createExternalWorkerJobQuery().correlationId(workerJob.getCorrelationId()).singleResult();
        assertThat(job).isNotNull();
        assertThat(job.getId()).isEqualTo(workerJob.getId());
        assertThat(job.getCorrelationId()).isEqualTo(workerJob.getCorrelationId());

        assertThat(managementService.createExternalWorkerJobQuery().correlationId("invalid").singleResult()).isNull();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testAcquireForUserOrGroups() {
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("externalWorkerJobQueryTest")
                .start();

        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("externalWorkerJobQueryTest")
                .start();

        List<ExternalWorkerJob> jobs = managementService.createExternalWorkerJobQuery().list();
        assertThat(jobs).hasSize(4);

        ExternalWorkerJob onlyUserJob = jobs.get(0);
        ExternalWorkerJob onlyGroupJob = jobs.get(1);
        ExternalWorkerJob userAndGroupJob = jobs.get(2);

        addUserIdentityLinkToJob(onlyUserJob, "gonzo");
        addGroupIdentityLinkToJob(onlyGroupJob, "bears");
        addGroupIdentityLinkToJob(userAndGroupJob, "frogs");
        addUserIdentityLinkToJob(userAndGroupJob, "fozzie");

        jobs = managementService.createExternalWorkerJobQuery()
                .forUserOrGroups("kermit", Collections.singleton("muppets"))
                .list();

        assertThat(jobs).isEmpty();

        jobs = managementService.createExternalWorkerJobQuery()
                .forUserOrGroups("gonzo", Collections.singleton("muppets"))
                .list();

        assertThat(jobs)
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(onlyUserJob.getId());

        jobs = managementService.createExternalWorkerJobQuery()
                .forUserOrGroups("fozzie", Collections.singleton("bears"))
                .list();

        assertThat(jobs)
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(onlyGroupJob.getId(), userAndGroupJob.getId());

        jobs = managementService.createExternalWorkerJobQuery()
                .forUserOrGroups(null, Collections.singleton("bears"))
                .list();

        assertThat(jobs)
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(onlyGroupJob.getId());

        jobs = managementService.createExternalWorkerJobQuery()
                .forUserOrGroups("fozzie", Collections.emptyList())
                .list();

        assertThat(jobs)
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(userAndGroupJob.getId());
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testOrQueryForUserOrGroups() {
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("externalWorkerJobQueryTest")
                .start();

        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("externalWorkerJobQueryTest")
                .start();

        List<ExternalWorkerJob> jobs = managementService.createExternalWorkerJobQuery().list();
        assertThat(jobs).hasSize(4);

        ExternalWorkerJob onlyUserJob = jobs.get(0);
        ExternalWorkerJob onlyGroupJob = jobs.get(1);
        ExternalWorkerJob userAndGroupJob = jobs.get(2);
        ExternalWorkerJob noLinkJob = jobs.get(3);

        addUserIdentityLinkToJob(onlyUserJob, "gonzo");
        addGroupIdentityLinkToJob(onlyGroupJob, "bears");
        addGroupIdentityLinkToJob(userAndGroupJob, "frogs");
        addUserIdentityLinkToJob(userAndGroupJob, "fozzie");

        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .forUserOrGroups("kermit", Collections.singleton("muppets"))
                    .jobId("invalid")
                .endOr()
                .list())
                .isEmpty();

        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .forUserOrGroups("gonzo", Collections.singleton("bears"))
                    .jobId("invalid")
                .endOr()
                .list())
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(onlyUserJob.getId(), onlyGroupJob.getId());

        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .forUserOrGroups("fozzie", Collections.singleton("bears"))
                    .jobId(noLinkJob.getId())
                .endOr()
                .list())
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(onlyGroupJob.getId(), userAndGroupJob.getId(), noLinkJob.getId());

        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .forUserOrGroups(null, Collections.singleton("frogs"))
                    .jobId("invalid")
                .endOr()
                .list())
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(userAndGroupJob.getId());

        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .forUserOrGroups("gonzo", Collections.emptyList())
                    .jobId("invalid")
                .endOr()
                .list())
                .extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(onlyUserJob.getId());
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testUnaquireWithJobId() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker1");

        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("customerService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker2");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().lockOwner("testWorker1");
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalOrder");

        ExternalWorkerJob job = query.singleResult();
        managementService.unacquireExternalWorkerJob(job.getId(), "testWorker1");
        
        assertThat(query.count()).isEqualTo(0);
        
        query = managementService.createExternalWorkerJobQuery().jobId(job.getId());
        job = query.singleResult();
        assertThat(job.getLockOwner()).isNull();
        assertThat(job.getLockExpirationTime()).isNull();

        query = managementService.createExternalWorkerJobQuery().lockOwner("testWorker2");
        assertThat(query.count()).isEqualTo(1);
        assertThat(query.list())
                .extracting(ExternalWorkerJob::getElementId)
                .containsExactlyInAnyOrder("externalCustomer1");

        final Job worker2Job = query.singleResult();
        
        assertThatThrownBy(() -> {
            managementService.unacquireExternalWorkerJob(worker2Job.getId(), "testWorker1");
            
        }).isInstanceOf(FlowableException.class)
                .hasMessage("ExternalWorkerJobEntity[id=" + worker2Job.getId()
                        + ", jobHandlerType=external-worker-complete, jobType=externalWorker, elementId=externalCustomer1, correlationId="
                        + worker2Job.getCorrelationId() + ", processInstanceId=" + worker2Job.getProcessInstanceId()
                        + ", executionId=" + worker2Job.getExecutionId() + ", processDefinitionId=" + worker2Job.getProcessDefinitionId()
                        + "] is locked with a different worker id");

        managementService.unacquireExternalWorkerJob(worker2Job.getId(), "testWorker2");
        
        assertThat(query.count()).isEqualTo(0);
        
        query = managementService.createExternalWorkerJobQuery().jobId(job.getId());
        job = query.singleResult();
        assertThat(job.getLockOwner()).isNull();
        assertThat(job.getLockExpirationTime()).isNull();
    }
    
    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testUnaquireWithWorkerId() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJob job1 = managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker1").get(0);

        ExternalWorkerJob job2 = managementService.createExternalWorkerJobAcquireBuilder()
                .topic("customerService", Duration.ofMinutes(10))
                .acquireAndLock(1, "testWorker1").get(0);

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery().lockOwner("testWorker1");
        assertThat(query.count()).isEqualTo(2);

        managementService.unacquireAllExternalWorkerJobsForWorker("testWorker2");
        assertThat(query.count()).isEqualTo(2);
        
        managementService.unacquireAllExternalWorkerJobsForWorker("testWorker1");
        assertThat(query.count()).isEqualTo(0);
        
        List<String> jobIds = new ArrayList<>();
        jobIds.add(job1.getId());
        jobIds.add(job2.getId());
        query = managementService.createExternalWorkerJobQuery().jobIds(jobIds);
        assertThat(query.count()).isEqualTo(2);
        
        List<ExternalWorkerJob> workerJobs = query.list();
        for (ExternalWorkerJob externalWorkerJob : workerJobs) {
            assertThat(externalWorkerJob.getLockOwner()).isNull();
            assertThat(externalWorkerJob.getLockExpirationTime()).isNull();
        }
    }
    
    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testUnaquireWithWorkerIdAndTenantId() {
        ProcessInstance tenant1Instance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("externalWorkerJobQueryTest")
                .overrideProcessDefinitionTenantId("tenant1")
                .start();
        
        ProcessInstance tenant2Instance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("externalWorkerJobQueryTest")
                .overrideProcessDefinitionTenantId("tenant2")
                .start();
        
        assertThat(managementService.createExternalWorkerJobQuery()
                .jobTenantId("tenant1").count()).isEqualTo(2);
        
        assertThat(managementService.createExternalWorkerJobQuery()
                .jobTenantId("tenant2").count()).isEqualTo(2);
        
        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("orderService", Duration.ofMinutes(10))
                .acquireAndLock(2, "testWorker1");

        managementService.createExternalWorkerJobAcquireBuilder()
                .topic("customerService", Duration.ofMinutes(10))
                .acquireAndLock(2, "testWorker2");

        ExternalWorkerJobQuery query = managementService.createExternalWorkerJobQuery()
                .lockOwner("testWorker1")
                .jobTenantId("tenant1");
        assertThat(query.count()).isEqualTo(1);
        
        query = managementService.createExternalWorkerJobQuery()
                .lockOwner("testWorker1")
                .jobTenantId("tenant2");
        assertThat(query.count()).isEqualTo(1);
        
        assertThatThrownBy(() -> {
            managementService.unacquireAllExternalWorkerJobsForWorker("testWorker2", "tenant1");
            
        }).isInstanceOf(FlowableException.class)
          .hasMessageContaining("provided worker id has external worker jobs from different tenant");
        
        ExternalWorkerJobEntity worker1Tenant2Job = (ExternalWorkerJobEntity) managementService.createExternalWorkerJobQuery().lockOwner("testWorker1").jobTenantId("tenant2").singleResult();
        ExternalWorkerJobEntity worker2Tenant1Job = (ExternalWorkerJobEntity) managementService.createExternalWorkerJobQuery().lockOwner("testWorker2").jobTenantId("tenant1").singleResult();

        processEngineConfiguration.getCommandExecutor().execute(new Command<Void>() {

            @Override
            public Void execute(CommandContext commandContext) {
                ExternalWorkerJobEntityManager externalWorkerJobEntityManager = processEngineConfiguration.getJobServiceConfiguration().getExternalWorkerJobEntityManager();
                worker1Tenant2Job.setTenantId("tenant1");
                externalWorkerJobEntityManager.update(worker1Tenant2Job);
                
                worker2Tenant1Job.setTenantId("tenant2");
                externalWorkerJobEntityManager.update(worker2Tenant1Job);
                
                return null;
            }
        });
        
        query = managementService.createExternalWorkerJobQuery()
                .lockOwner("testWorker1")
                .jobTenantId("tenant1");
        assertThat(query.count()).isEqualTo(2);
        
        query = managementService.createExternalWorkerJobQuery()
                .lockOwner("testWorker2")
                .jobTenantId("tenant2");
        assertThat(query.count()).isEqualTo(2);
        
        managementService.unacquireAllExternalWorkerJobsForWorker("testWorker2", "tenant2");
        assertThat(managementService.createExternalWorkerJobQuery()
                .lockOwner("testWorker2").count()).isEqualTo(0);
        
        managementService.unacquireAllExternalWorkerJobsForWorker("testWorker1", "tenant1");
        
        managementService.unacquireAllExternalWorkerJobsForWorker("testWorker1");
        assertThat(managementService.createExternalWorkerJobQuery()
                .lockOwner("testWorker1").count()).isEqualTo(0);
        
        query = managementService.createExternalWorkerJobQuery().processInstanceId(tenant1Instance.getId());
        assertThat(query.count()).isEqualTo(2);
        
        for (ExternalWorkerJob externalWorkerJob : query.list()) {
            assertThat(externalWorkerJob.getLockOwner()).isNull();
            assertThat(externalWorkerJob.getLockExpirationTime()).isNull();
        }
        
        query = managementService.createExternalWorkerJobQuery().processInstanceId(tenant2Instance.getId());
        assertThat(query.count()).isEqualTo(2);
        
        for (ExternalWorkerJob externalWorkerJob : query.list()) {
            assertThat(externalWorkerJob.getLockOwner()).isNull();
            assertThat(externalWorkerJob.getLockExpirationTime()).isNull();
        }
    }

    protected void addUserIdentityLinkToJob(Job job, String userId) {
        managementService.executeCommand(commandContext -> {
            processEngineConfiguration.getIdentityLinkServiceConfiguration().getIdentityLinkService()
                    .createScopeIdentityLink(null, job.getCorrelationId(), ScopeTypes.EXTERNAL_WORKER, userId, null, IdentityLinkType.PARTICIPANT);

            return null;
        });
    }

    protected void addGroupIdentityLinkToJob(Job job, String groupId) {
        managementService.executeCommand(commandContext -> {
            processEngineConfiguration.getIdentityLinkServiceConfiguration().getIdentityLinkService()
                    .createScopeIdentityLink(null, job.getCorrelationId(), ScopeTypes.EXTERNAL_WORKER, null, groupId, IdentityLinkType.PARTICIPANT);
            return null;
        });
    }

    private void createExternalWorkerJobWithHandlerType(String handlerType) {
        CommandExecutor commandExecutor = processEngineConfiguration.getCommandExecutor();
        commandExecutor.execute(new Command<Void>() {

            @Override
            public Void execute(CommandContext commandContext) {
                JobService jobService = CommandContextUtil.getJobService(commandContext);
                ExternalWorkerJobEntity jobEntity = jobService.createExternalWorkerJob();
                jobEntity.setJobType(Job.JOB_TYPE_EXTERNAL_WORKER);
                //jobEntity.setLockOwner(UUID.randomUUID().toString());
                jobEntity.setRetries(0);
                jobEntity.setJobHandlerType(handlerType);

                StringWriter stringWriter = new StringWriter();
                NullPointerException exception = new NullPointerException();
                exception.printStackTrace(new PrintWriter(stringWriter));
                jobEntity.setExceptionStacktrace(stringWriter.toString());

                jobService.insertExternalWorkerJob(jobEntity);
                assertThat(jobEntity.getId()).isNotNull();
                return null;
            }
        });
    }

    private ExternalWorkerJobEntity createExternalWorkerJobWithScope(String scopeType, String scopeId, String elementId) {
        return managementService.executeCommand(commandContext -> {
            JobService jobService = CommandContextUtil.getJobService(commandContext);
            ExternalWorkerJobEntity jobEntity = jobService.createExternalWorkerJob();
            jobEntity.setJobType(Job.JOB_TYPE_EXTERNAL_WORKER);
            jobEntity.setScopeType(scopeType);
            jobEntity.setScopeId(scopeId);
            jobEntity.setElementId(elementId);
            jobService.insertExternalWorkerJob(jobEntity);
            assertThat(jobEntity.getId()).isNotNull();
            return jobEntity;
        });
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testOrQuery() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJob orderJob1 = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .elementId("externalOrder")
                .singleResult();
        ExternalWorkerJob customerJob1 = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .elementId("externalCustomer1")
                .singleResult();
        ExternalWorkerJob orderJob2 = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance2.getId())
                .elementId("externalOrder")
                .singleResult();
        assertThat(orderJob1).isNotNull();
        assertThat(customerJob1).isNotNull();
        assertThat(orderJob2).isNotNull();

        // OR query: match by jobId(orderJob1) OR processInstanceId(processInstance2)
        List<ExternalWorkerJob> jobs = managementService.createExternalWorkerJobQuery()
                .or()
                    .jobId(orderJob1.getId())
                    .processInstanceId(processInstance2.getId())
                .endOr()
                .list();
        // orderJob1 + both jobs from processInstance2
        assertThat(jobs).hasSize(3);
        assertThat(jobs).extracting(ExternalWorkerJob::getId)
                .contains(orderJob1.getId(), orderJob2.getId());

        // OR query: match by specific job IDs using jobId OR elementId scoped to a process
        jobs = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .or()
                    .jobId(orderJob1.getId())
                    .elementId("externalCustomer1")
                .endOr()
                .list();
        assertThat(jobs).hasSize(2);
        assertThat(jobs).extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(orderJob1.getId(), customerJob1.getId());

        // OR with no match
        assertThat(managementService.createExternalWorkerJobQuery()
                .or()
                    .processInstanceId("nonexistent")
                    .executionId("nonexistent")
                .endOr()
                .count()).isZero();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testOrWithAndQuery() {
        ProcessInstance processInstance1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance processInstance2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        // AND (processInstanceId) + OR (elementId OR elementId)
        List<ExternalWorkerJob> jobs = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .or()
                    .elementId("externalOrder")
                    .elementId("externalCustomer1")
                .endOr()
                .list();
        // In OR the last setter wins, so only externalCustomer1 matches within OR scope
        // Combined with AND processInstanceId, returns 1 job
        assertThat(jobs).hasSize(1);
        assertThat(jobs.get(0).getElementId()).isEqualTo("externalCustomer1");

        // Test with different OR fields
        ExternalWorkerJob orderJob1 = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .elementId("externalOrder")
                .singleResult();

        jobs = managementService.createExternalWorkerJobQuery()
                .processInstanceId(processInstance1.getId())
                .or()
                    .jobId(orderJob1.getId())
                    .elementId("externalCustomer1")
                .endOr()
                .list();
        assertThat(jobs).hasSize(2);

        // AND with non-matching processInstanceId + OR should return empty
        assertThat(managementService.createExternalWorkerJobQuery()
                .processInstanceId("nonexistent")
                .or()
                    .elementId("externalOrder")
                    .elementId("externalCustomer1")
                .endOr()
                .count()).isZero();
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testOrQueryErrors() {
        runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        assertThatThrownBy(() -> managementService.createExternalWorkerJobQuery().or().or())
                .isInstanceOf(FlowableException.class)
                .hasMessageContaining("the query is already in an or statement");

        assertThatThrownBy(() -> managementService.createExternalWorkerJobQuery().endOr())
                .isInstanceOf(FlowableException.class)
                .hasMessageContaining("endOr() can only be called after calling or()");
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/api/mgmt/ExternalWorkerJobQueryTest.bpmn20.xml")
    public void testConsecutiveOrQuery() {
        ProcessInstance pi1 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance pi2 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");
        ProcessInstance pi3 = runtimeService.startProcessInstanceByKey("externalWorkerJobQueryTest");

        ExternalWorkerJob job1Order = managementService.createExternalWorkerJobQuery()
                .processInstanceId(pi1.getId()).elementId("externalOrder").singleResult();
        ExternalWorkerJob job2Order = managementService.createExternalWorkerJobQuery()
                .processInstanceId(pi2.getId()).elementId("externalOrder").singleResult();

        // First OR group matches {job1Order, all pi2 jobs}, second matches {all pi2 jobs, all pi3 jobs}
        // Intersection = pi2's jobs (2 jobs)
        List<ExternalWorkerJob> jobs = managementService.createExternalWorkerJobQuery()
                .or()
                    .jobId(job1Order.getId())
                    .processInstanceId(pi2.getId())
                .endOr()
                .or()
                    .processInstanceId(pi2.getId())
                    .processInstanceId(pi3.getId())
                .endOr()
                .list();
        // Second OR group: last setter wins -> processInstanceId=pi3. So second group matches pi3 only.
        // Intersection of {job1Order, pi2 jobs} AND {pi3 jobs} = empty
        assertThat(jobs).hasSize(0);

        // Let's use different fields instead:
        jobs = managementService.createExternalWorkerJobQuery()
                .or()
                    .jobId(job1Order.getId())
                    .processInstanceId(pi2.getId())
                .endOr()
                .or()
                    .jobId(job2Order.getId())
                    .processInstanceId(pi1.getId())
                .endOr()
                .list();
        // First group: {job1Order} union {pi2's 2 jobs} = {job1Order, job2Order, job2Customer}
        // Second group: {job2Order} union {pi1's 2 jobs} = {job2Order, job1Order, job1Customer}
        // Intersection: {job1Order, job2Order} - both appear in both groups
        assertThat(jobs).hasSize(2);
        assertThat(jobs).extracting(ExternalWorkerJob::getId)
                .containsExactlyInAnyOrder(job1Order.getId(), job2Order.getId());
    }

}

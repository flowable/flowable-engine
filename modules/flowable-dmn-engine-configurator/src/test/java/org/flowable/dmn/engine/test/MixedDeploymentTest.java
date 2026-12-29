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
package org.flowable.dmn.engine.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Collections;
import java.util.List;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.impl.DefaultTenantProvider;
import org.flowable.common.engine.impl.interceptor.EngineConfigurationConstants;
import org.flowable.dmn.api.DmnDecision;
import org.flowable.dmn.api.DmnHistoricDecisionExecution;
import org.flowable.dmn.api.DmnRepositoryService;
import org.flowable.dmn.engine.DmnEngineConfiguration;
import org.flowable.dmn.engine.DmnEngines;
import org.flowable.dmn.test.runtime.ThrowingTestBean;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.Deployment;
import org.flowable.variable.api.history.HistoricVariableInstance;
import org.junit.jupiter.api.Test;

/**
 * @author Yvo Swillens
 * @author Filip Hrisafov
 */
public class MixedDeploymentTest extends AbstractFlowableDmnEngineConfiguratorTest {

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn" })
    public void deploySingleProcessAndDecisionTable() {
        try {
            ProcessDefinition processDefinition = repositoryService.createProcessDefinitionQuery()
                    .latestVersion()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .singleResult();

            assertThat(processDefinition).isNotNull();
            assertThat(processDefinition.getKey()).isEqualTo("oneDecisionTaskProcess");

            DmnRepositoryService dmnRepositoryService = DmnEngines.getDefaultDmnEngine().getDmnRepositoryService();
            DmnDecision definition = dmnRepositoryService.createDecisionQuery()
                    .latestVersion()
                    .decisionKey("decision1")
                    .singleResult();

            assertThat(definition).isNotNull();
            assertThat(definition.getKey()).isEqualTo("decision1");

            List<DmnDecision> decisionsList = repositoryService.getDecisionsForProcessDefinition(processDefinition.getId());
            assertThat(decisionsList)
                    .extracting(DmnDecision::getKey)
                    .containsExactly("decision1");
        } finally {
            deleteAllDmnDeployments();
        }
    }
    
    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn" })
    public void testDecisionTaskExecution() {
        try {
            ProcessInstance processInstance = runtimeService
                    .startProcessInstanceByKey("oneDecisionTaskProcess", Collections.singletonMap("inputVariable1", (Object) 1));
            List<HistoricVariableInstance> variables = historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(processInstance.getId()).orderByVariableName().asc().list();
            assertThat(variables)
                    .extracting(HistoricVariableInstance::getVariableName, HistoricVariableInstance::getValue)
                    .containsExactly(
                            tuple("inputVariable1", 1),
                            tuple("outputVariable1", "result1")
                    );
        } finally {
            deleteAllDmnDeployments();
        }
    }
    
    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn" })
    public void testFailedDecisionTask() {
        try {
            assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("oneDecisionTaskProcess"))
                    .isExactlyInstanceOf(FlowableIllegalStateException.class)
                    .hasMessageContaining("DMN decision with key decision1 execution failed")
                    .satisfies(e -> {
                        FlowableException exception = (FlowableException) e;
                        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
                        assertThat(exception.getFailureDetails())
                                .extracting(FlowableFailureDetail::getCode, detail -> detail.getDefinition().getKey(),
                                        detail -> detail.getDefinition().getName(), detail -> detail.getDefinition().getType(),
                                        detail -> detail.getElement().getId())
                                .containsExactly(tuple(FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY, "decision1", "Full Decision",
                                        "dmn", "rule-1:input-1"));
                    })
                    .cause()
                    .isExactlyInstanceOf(FlowableIllegalStateException.class)
                    .hasMessageContaining("Unknown property used in expression: #{inputVariable1 == 1}")
                    .rootCause()
                    .hasMessageContaining("Cannot resolve identifier 'inputVariable1'");
        } finally {
            deleteAllDmnDeployments();
        }
    }
    
    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/uniqueHitPolicyViolation.dmn" })
    public void testHitPolicyViolationInDecisionTaskHasDetailForEveryRule() {
        try {
            assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("oneDecisionTaskProcess", Collections.singletonMap("inputVariable1", 1)))
                    .isExactlyInstanceOf(FlowableIllegalStateException.class)
                    .hasMessageContaining("DMN decision with key decision1 execution failed")
                    .satisfies(e -> {
                        FlowableException exception = (FlowableException) e;
                        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.DECISION_FAILED);
                        assertThat(exception.getFailureDetails())
                                .extracting(FlowableFailureDetail::getCode, detail -> detail.getDefinition().getKey(),
                                        detail -> detail.getDefinition().getType(), detail -> detail.getElement().getId())
                                .containsExactlyInAnyOrder(
                                        tuple(FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "decision1", "dmn", "rule-1"),
                                        tuple(FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "decision1", "dmn", "rule-2"));
                    });
        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/throwingBean.dmn" })
    public void testUnexpectedExceptionInDecisionTaskHasNoFailureCode() {
        try {
            assertThatThrownBy(() -> runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .transientVariable("inputVariable1", 1)
                    .transientVariable("testBean", new ThrowingTestBean())
                    .start())
                    .isExactlyInstanceOf(FlowableException.class)
                    .hasMessageContaining("DMN decision with key decision1 execution failed")
                    .satisfies(e -> {
                        assertThat(((FlowableException) e).getFailureCode()).isNull();
                        assertThat(((FlowableException) e).getFailureDetails()).isEmpty();
                    });
        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/throwingBean.dmn",
            "org/flowable/dmn/engine/test/deployment/startingProcess.bpmn20.xml" })
    public void testUnhandledBusinessErrorOfDecisionPointsToTheActivityThatPropagatesIt() {
        try {
            assertThatThrownBy(() -> runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("startingProcess")
                    .transientVariable("starter", new ProcessStarter(runtimeService))
                    .start())
                    .isExactlyInstanceOf(BpmnError.class)
                    .satisfies(e -> {
                        FlowableException exception = (FlowableException) e;
                        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
                        assertThat(exception.getFailureDetails())
                                .extracting(detail -> detail.getDefinition().getKey(), detail -> detail.getElement().getId(),
                                        FlowableFailureDetail::getMessage)
                                .containsExactly(tuple("startingProcess", "startChild", "Error from decision"));
                    });
        } finally {
            deleteAllDmnDeployments();
        }
    }

    public static class ProcessStarter {

        protected final RuntimeService runtimeService;

        public ProcessStarter(RuntimeService runtimeService) {
            this.runtimeService = runtimeService;
        }

        public void start() {
            runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .transientVariable("inputVariable1", 1)
                    .transientVariable("testBean", new ThrowingTestBean() {

                        @Override
                        public String getThrowingValue() {
                            throw new BpmnError("decisionError", "Error from decision");
                        }
                    })
                    .start();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/throwingBean.dmn" })
    public void testUnexpectedExceptionWithFailureCodeInDecisionTaskIsNotAClientException() {
        FlowableException exception = new FlowableException("Unexpected failure");
        exception.setFailureCode(FlowableFailureCodes.SCRIPT_FAILED);

        try {
            assertThatThrownBy(() -> runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .transientVariable("inputVariable1", 1)
                    .transientVariable("testBean", new ThrowingTestBean() {

                        @Override
                        public String getThrowingValue() {
                            throw exception;
                        }
                    })
                    .start())
                    .isExactlyInstanceOf(FlowableException.class)
                    .hasMessageContaining("DMN decision with key decision1 execution failed")
                    .hasCause(exception)
                    .satisfies(e -> {
                        assertThat(((FlowableException) e).getFailureCode()).isNull();
                        assertThat(((FlowableException) e).getFailureDetails()).isEmpty();
                    });
        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskNoHitsErrorProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn" })
    public void testNoHitsDecisionTask() {
        try {
            assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("oneDecisionTaskProcess", Collections.singletonMap("inputVariable1", (Object) 2)))
                    .isExactlyInstanceOf(FlowableIllegalStateException.class)
                    .hasMessageContaining("did not hit any rules for the provided input");
        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskNoHitsErrorProcess.bpmn20.xml"})
    public void testDecisionNotFound() {
        try {
            assertThatThrownBy(() -> runtimeService.startProcessInstanceByKey("oneDecisionTaskProcess", Collections.singletonMap("inputVariable1", (Object) 2)))
                    .isInstanceOf(FlowableException.class)
                    .hasMessageContaining("No decision found for key: decision1")
                    .hasMessageNotContaining("tenant");
        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessFallBackToDefaultTenant.bpmn20.xml" },
        tenantId = "flowable"
    )
    public void testDecisionTaskExecutionInAnotherDeploymentAndTenant() {
        deployDecisionAndAssertProcessExecuted();
    }
    
    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessFallBackToDefaultTenant.bpmn20.xml" },
        tenantId = "someTenant"
    )
    public void testDecisionTaskExecutionWithGlobalTenantFallback() {
        deployDecisionWithGlobalTenantFallback();
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml" }
    )
    public void testDecisionTaskExecutionInAnotherDeploymentAndTenantDefaultBehavior() {
        assertThatThrownBy(this::deployDecisionAndAssertProcessExecuted)
                .isInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessageContaining("Process definition with key 'oneDecisionTaskProcess' and tenantId 'flowable' was not found");
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessFallBackToDefaultTenantFalse.bpmn20.xml" },
        tenantId = "flowable"
    )
    public void testDecisionTaskExecutionInAnotherDeploymentAndTenantFalse() {
        assertThatThrownBy(this::deployDecisionAndAssertProcessExecuted)
                .isInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessageContainingAll("No decision found for key: decision1", "and tenant id: flowable");
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessFallBackToDefaultTenantFalse.bpmn20.xml" },
        tenantId = "flowable"
    )
    public void testDecisionTaskExecutionInAnotherDeploymentAndTenantFallbackFalseWithoutDeployment() {
        deleteAllDmnDeployments();
        org.flowable.engine.repository.Deployment deployment = repositoryService.createDeployment().
            addClasspathResource("org/flowable/dmn/engine/test/deployment/simple.dmn").
            tenantId("anotherTenant").
            deploy();
        try {
            assertThatThrownBy(this::assertDmnProcessExecuted)
                    .isInstanceOf(FlowableObjectNotFoundException.class)
                    .hasMessageContainingAll("No decision found for key: decision1", "and tenant id: flowable");
        } finally {
            this.repositoryService.deleteDeployment(deployment.getId(), true);
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = { "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessFallBackToDefaultTenant.bpmn20.xml" },
        tenantId = "flowable"
    )
    public void testDecisionTaskExecutionInAnotherDeploymentAndTenantFallbackTrueWithoutDeployment() {
        org.flowable.engine.repository.Deployment deployment = repositoryService.createDeployment().
            addClasspathResource("org/flowable/dmn/engine/test/deployment/simple.dmn").
            tenantId("anotherTenant").
            deploy();
        try {
            assertThatThrownBy(this::assertDmnProcessExecuted)
                    .isInstanceOf(FlowableObjectNotFoundException.class)
                    .hasMessageContaining("No decision found for key: decision1. There was also no fall back decision table found without tenant.");
        } finally {
            this.repositoryService.deleteDeployment(deployment.getId(), true);
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = {
            "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessSameDeployment.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn"
    })
    public void testDecisionTaskExecutionWithSameDeployment() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("oneDecisionTaskProcess")
                .variable("inputVariable1", 1)
                .start();

        assertThat(historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstance.getId())
                .variableName("outputVariable1")
                .singleResult())
                .extracting(HistoricVariableInstance::getValue)
                .isEqualTo("result1");

        try {
            // Same deployment decision should be used from parent deployment
            DmnEngines.getDefaultDmnEngine()
                    .getDmnRepositoryService()
                    .createDeployment()
                    .addClasspathResource("org/flowable/dmn/engine/test/deployment/simpleV2.dmn")
                    .deploy();

            processInstance = runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .variable("inputVariable1", 1)
                    .start();

            assertThat(historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(processInstance.getId())
                    .variableName("outputVariable1")
                    .singleResult())
                    .extracting(HistoricVariableInstance::getValue)
                    .isEqualTo("result1");

        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = {
            "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessSameDeployment.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn"
    }, tenantId = "flowable")
    public void testDecisionTaskExecutionWithSameDeploymentInTenant() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("oneDecisionTaskProcess")
                .variable("inputVariable1", 1)
                .tenantId("flowable")
                .start();

        assertThat(historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstance.getId())
                .variableName("outputVariable1")
                .singleResult())
                .extracting(HistoricVariableInstance::getValue)
                .isEqualTo("result1");

        try {
            // Same deployment decision should be used from parent deployment
            DmnEngines.getDefaultDmnEngine()
                    .getDmnRepositoryService()
                    .createDeployment()
                    .addClasspathResource("org/flowable/dmn/engine/test/deployment/simpleV2.dmn")
                    .tenantId("flowable")
                    .deploy();

            processInstance = runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .variable("inputVariable1", 1)
                    .tenantId("flowable")
                    .start();

            assertThat(historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(processInstance.getId())
                    .variableName("outputVariable1")
                    .singleResult())
                    .extracting(HistoricVariableInstance::getValue)
                    .isEqualTo("result1");

        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = {
            "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcess.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn"
    })
    public void testDecisionTaskExecutionWithSameDeploymentGlobal() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("oneDecisionTaskProcess")
                .variable("inputVariable1", 1)
                .start();

        assertThat(historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstance.getId())
                .variableName("outputVariable1")
                .singleResult())
                .extracting(HistoricVariableInstance::getValue)
                .isEqualTo("result1");

        try {
            // Same deployment decision should be used from parent deployment
            DmnEngines.getDefaultDmnEngine()
                    .getDmnRepositoryService()
                    .createDeployment()
                    .addClasspathResource("org/flowable/dmn/engine/test/deployment/simpleV2.dmn")
                    .deploy();

            processInstance = runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .variable("inputVariable1", 1)
                    .start();

            assertThat(historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(processInstance.getId())
                    .variableName("outputVariable1")
                    .singleResult())
                    .extracting(HistoricVariableInstance::getValue)
                    .isEqualTo("result1");

        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = {
            "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessSameDeploymentFalse.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn"
    })
    public void testDecisionTaskExecutionWithSameDeploymentFalse() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("oneDecisionTaskProcess")
                .variable("inputVariable1", 1)
                .start();

        assertThat(historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstance.getId())
                .variableName("outputVariable1")
                .singleResult())
                .extracting(HistoricVariableInstance::getValue)
                .isEqualTo("result1");

        try {
            // Latest decision should be used
            DmnEngines.getDefaultDmnEngine()
                    .getDmnRepositoryService()
                    .createDeployment()
                    .addClasspathResource("org/flowable/dmn/engine/test/deployment/simpleV2.dmn")
                    .deploy();

            processInstance = runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .variable("inputVariable1", 1)
                    .start();

            assertThat(historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(processInstance.getId())
                    .variableName("outputVariable1")
                    .singleResult())
                    .extracting(HistoricVariableInstance::getValue)
                    .isEqualTo("result1V2");

        } finally {
            deleteAllDmnDeployments();
        }
    }

    @Test
    @Deployment(resources = {
            "org/flowable/dmn/engine/test/deployment/oneDecisionTaskProcessSameDeploymentFalse.bpmn20.xml",
            "org/flowable/dmn/engine/test/deployment/simple.dmn"
    }, tenantId = "flowable")
    public void testDecisionTaskExecutionWithSameDeploymentFalseInTenant() {
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("oneDecisionTaskProcess")
                .variable("inputVariable1", 1)
                .tenantId("flowable")
                .start();

        assertThat(historyService.createHistoricVariableInstanceQuery().processInstanceId(processInstance.getId()).variableName("outputVariable1")
                .singleResult())
                .extracting(HistoricVariableInstance::getValue)
                .isEqualTo("result1");

        try {
            // Latest decision should be used
            DmnEngines.getDefaultDmnEngine()
                    .getDmnRepositoryService()
                    .createDeployment()
                    .addClasspathResource("org/flowable/dmn/engine/test/deployment/simpleV2.dmn")
                    .tenantId("flowable")
                    .deploy();

            processInstance = runtimeService.createProcessInstanceBuilder()
                    .processDefinitionKey("oneDecisionTaskProcess")
                    .variable("inputVariable1", 1)
                    .tenantId("flowable")
                    .start();

            assertThat(historyService.createHistoricVariableInstanceQuery().processInstanceId(processInstance.getId()).variableName("outputVariable1")
                    .singleResult())
                    .extracting(HistoricVariableInstance::getValue)
                    .isEqualTo("result1V2");

        } finally {
            deleteAllDmnDeployments();
        }
    }

    protected void deployDecisionAndAssertProcessExecuted() {
        org.flowable.engine.repository.Deployment deployment = repositoryService.createDeployment().
            addClasspathResource("org/flowable/dmn/engine/test/deployment/simple.dmn").
            tenantId("").
            deploy();
        try {
            assertDmnProcessExecuted();
        } finally {
            this.repositoryService.deleteDeployment(deployment.getId(), true);
            deleteAllDmnDeployments();
        }
    }
    
    protected void deployDecisionWithGlobalTenantFallback() {
        DmnEngineConfiguration dmnEngineConfiguration = (DmnEngineConfiguration) processEngineConfiguration.getEngineConfigurations().get(
                        EngineConfigurationConstants.KEY_DMN_ENGINE_CONFIG);
        
        DefaultTenantProvider originalDefaultTenantProvider = dmnEngineConfiguration.getDefaultTenantProvider();
        dmnEngineConfiguration.setFallbackToDefaultTenant(true);
        dmnEngineConfiguration.setDefaultTenantValue("defaultFlowable");
        
        org.flowable.engine.repository.Deployment deployment = repositoryService.createDeployment().
            addClasspathResource("org/flowable/dmn/engine/test/deployment/simple.dmn").
            tenantId("defaultFlowable").
            deploy();
        
        try {
            ProcessInstance processInstance = runtimeService.startProcessInstanceByKeyAndTenantId(
                    "oneDecisionTaskProcess", Collections.singletonMap("inputVariable1", (Object) 1), "someTenant");
            List<HistoricVariableInstance> variables = historyService.createHistoricVariableInstanceQuery()
                    .processInstanceId(processInstance.getId()).orderByVariableName().asc().list();

            assertThat(variables)
                    .extracting(HistoricVariableInstance::getVariableName, HistoricVariableInstance::getValue)
                    .containsExactly(
                            tuple("inputVariable1", 1),
                            tuple("outputVariable1", "result1")
                    );
            DmnHistoricDecisionExecution decisionExecution = dmnEngineConfiguration.getDmnHistoryService()
                    .createHistoricDecisionExecutionQuery()
                    .instanceId(processInstance.getId())
                    .singleResult();

            assertThat(decisionExecution).isNotNull();
            assertThat(decisionExecution.getTenantId()).isEqualTo("someTenant");

        } finally {
            dmnEngineConfiguration.setFallbackToDefaultTenant(false);
            dmnEngineConfiguration.setDefaultTenantProvider(originalDefaultTenantProvider);
            this.repositoryService.deleteDeployment(deployment.getId(), true);
            deleteAllDmnDeployments();
        }
    }

    protected void assertDmnProcessExecuted() {
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKeyAndTenantId(
                "oneDecisionTaskProcess",
                Collections.singletonMap("inputVariable1", (Object) 1),
                "flowable");
        List<HistoricVariableInstance> variables = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstance.getId()).orderByVariableName().asc().list();

        assertThat(variables)
                .extracting(HistoricVariableInstance::getVariableName, HistoricVariableInstance::getValue)
                .containsExactly(
                        tuple("inputVariable1", 1),
                        tuple("outputVariable1", "result1")
                );

        DmnEngineConfiguration dmnEngineConfiguration = (DmnEngineConfiguration) processEngineConfiguration.getEngineConfigurations().get(
                EngineConfigurationConstants.KEY_DMN_ENGINE_CONFIG);
        DmnHistoricDecisionExecution decisionExecution = dmnEngineConfiguration.getDmnHistoryService()
                .createHistoricDecisionExecutionQuery()
                .instanceId(processInstance.getId())
                .singleResult();

        assertThat(decisionExecution).isNotNull();
        assertThat(decisionExecution.getTenantId()).isEqualTo("flowable");
    }



    protected void deleteAllDmnDeployments() {
        DmnEngineConfiguration dmnEngineConfiguration = (DmnEngineConfiguration) processEngineConfiguration.getEngineConfigurations()
            .get(EngineConfigurationConstants.KEY_DMN_ENGINE_CONFIG);
        dmnEngineConfiguration.getDmnRepositoryService().createDeploymentQuery().list().stream()
        .forEach(
            deployment -> dmnEngineConfiguration.getDmnRepositoryService().deleteDeployment(deployment.getId())
        );
    }

}

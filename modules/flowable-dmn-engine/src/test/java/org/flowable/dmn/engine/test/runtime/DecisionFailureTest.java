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
package org.flowable.dmn.engine.test.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.dmn.api.DecisionExecutionAuditContainer;
import org.flowable.dmn.engine.FlowableDmnExpressionException;
import org.flowable.dmn.engine.RuleEngineExecutor;
import org.flowable.dmn.engine.impl.hitpolicy.AbstractHitPolicy;
import org.flowable.dmn.engine.test.BaseFlowableDmnTest;
import org.flowable.dmn.engine.test.DmnDeployment;
import org.junit.jupiter.api.Test;

/**
 * Tests the failure code and the failure details of a failed decision execution.
 */
class DecisionFailureTest extends BaseFlowableDmnTest {

    protected static final String DECISIONS = "org/flowable/dmn/engine/test/runtime/DecisionFailureTest.dmn";

    @Test
    @DmnDeployment(resources = DECISIONS)
    void unknownPropertyInInputEntry() {
        DecisionExecutionAuditContainer result = execute("unknownInput", 5);

        assertThat(result.getExceptionMessage()).contains("Cannot resolve identifier 'unknownVariable'");
        assertThat(result.getRuleExecutions().get(2).getConditionResults())
                .extracting(execution -> execution.getId(), execution -> execution.getException())
                .containsExactly(tuple("unknownInputInputEntry2", result.getExceptionMessage()));
        assertExpressionFailure(result, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "unknownInput", "Unknown property in input", "rule-2:input-1", null);
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void unknownPropertyInOutputEntry() {
        DecisionExecutionAuditContainer result = execute("unknownOutput", 5);

        assertThat(result.getExceptionMessage()).contains("Cannot resolve identifier 'unknownVariable'");
        assertThat(result.getRuleExecutions().get(1).getConclusionResults())
                .extracting(execution -> execution.getId(), execution -> execution.getException())
                .containsExactly(tuple("unknownOutputOutputEntry1", result.getExceptionMessage()));
        assertExpressionFailure(result, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "unknownOutput", "Unknown property in output", "rule-1:output-1", "Output 1");
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void syntaxErrorInInputEntry() {
        assertExpressionFailure(execute("syntaxInput", 5), FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX,
                "syntaxInput", "Syntax error in input", "rule-1:input-1", null);
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void syntaxErrorInOutputEntry() {
        assertExpressionFailure(execute("syntaxOutput", 5), FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX,
                "syntaxOutput", "Syntax error in output", "rule-1:output-1", "Output 1");
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void inputEntryIsNotBoolean() {
        DecisionExecutionAuditContainer result = execute("beanInput", Map.of("inputVariable1", 5, "testBean", new NumberBean()));

        assertThat(result.getExceptionMessage()).isEqualTo("condition expression returns non-Boolean: 5 (java.lang.Integer)");
        assertExpressionFailure(result, FlowableFailureCodes.DETAIL_EXPRESSION_NOT_BOOLEAN, "beanInput", "Bean in input", "rule-1:input-1", null);
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void unexpectedExceptionOfBeanHasNoFailureCode() {
        RuntimeException exception = new RuntimeException("Unexpected failure");

        for (String decisionKey : List.of("beanInput", "beanOutput")) {
            DecisionExecutionAuditContainer result = execute(decisionKey, new FailingBean(exception));

            assertThat(result.isFailed()).isTrue();
            assertThat(result.getExceptionMessage()).isEqualTo("Unexpected failure");
            assertNoFailure(result, exception);
        }
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void businessErrorWithoutFailureCodeIsWrapped() {
        BusinessError error = new TestBusinessError("Business error");

        for (String decisionKey : List.of("beanInput", "beanOutput")) {
            assertNoFailure(execute(decisionKey, new FailingBean(error)), error);
        }
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void existingLocationIsKept() {
        FlowableFailureDetail locatedDetail = new FlowableFailureDetail("custom-detail", "Located");
        locatedDetail.setDefinition(new FlowableFailureDefinition("processId", "processKey", "Process", "bpmn"));
        FlowableFailureDetail otherDetail = new FlowableFailureDetail("custom-detail", "Not located");
        FlowableIllegalStateException exception = new FlowableIllegalStateException("Failure of a started instance");
        exception.setFailureCode("CUSTOM");
        exception.setFailureDetails(List.of(locatedDetail, otherDetail));

        DecisionExecutionAuditContainer result = execute("beanOutput", new FailingBean(exception));

        assertThat(result.getException()).isSameAs(exception);
        assertThat(exception.getFailureCode()).isEqualTo("CUSTOM");
        assertThat(exception.getFailureDetails()).containsExactly(locatedDetail, otherDetail);
        assertThat(locatedDetail.getDefinition().getId()).isEqualTo("processId");
        assertThat(locatedDetail.getElement()).isNull();
        assertThat(otherDetail.getDefinition().getKey()).isEqualTo("beanOutput");
        assertThat(otherDetail.getElement().getId()).isEqualTo("rule-1:output-1");
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void uniqueHitPolicyViolated() {
        assertDecisionFailure(execute("uniqueRuleIds", 9), "HitPolicy UNIQUE violated.",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "uniqueRuleIds", "Unique with rule ids",
                "rule-1", "rule-3");
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void uniqueHitPolicyViolatedWithOneKnownRuleId() {
        assertDecisionFailure(execute("uniqueOneRuleId", 9), "HitPolicy UNIQUE violated.",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "uniqueOneRuleId", "Unique with one rule id",
                "rule-1", "rule-3");
    }

    @Test
    @DmnDeployment(resources = "org/flowable/dmn/engine/test/runtime/HitPolicyUniqueTest.uniqueHitPolicyViolated.dmn")
    void uniqueHitPolicyViolatedWithoutRuleIds() {
        assertDecisionFailure(execute("decision1", 9), "HitPolicy UNIQUE violated.",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "decision1", "Full Decision", "rule-1", "rule-3");
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void anyHitPolicyViolated() {
        assertDecisionFailure(execute("anyRuleIds", 2), "HitPolicy ANY violated.",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "anyRuleIds", "Any with rule ids",
                "rule-1", "rule-3");
    }

    @Test
    @DmnDeployment(resources = "org/flowable/dmn/engine/test/runtime/HitPolicyAnyTest.anyHitPolicyViolated.dmn")
    void anyHitPolicyViolatedWithoutRuleIds() {
        assertDecisionFailure(execute("decision1", 2), "HitPolicy ANY violated.",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "decision1", "Full Decision", "rule-1", "rule-3");
    }

    @Test
    @DmnDeployment(resources = "org/flowable/dmn/engine/test/runtime/HitPolicyPriorityTest.priorityHitPolicyCompoundNoOutputValues.dmn")
    void priorityHitPolicyWithoutOutputValues() {
        assertDecisionFailure(execute("decision1", 5), "HitPolicy PRIORITY violated; no output values present.",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "decision1", "Full Decision", (String) null);
        assertNotFailedWithoutStrictMode("decision1", 5);
    }

    @Test
    @DmnDeployment(resources = "org/flowable/dmn/engine/test/runtime/HitPolicyOutputOrderTest.outputOrderHitPolicyNoOutputValues.dmn")
    void outputOrderHitPolicyWithoutOutputValues() {
        assertDecisionFailure(execute("decision1", 5), "HitPolicy: OUTPUT ORDER violated; no output values present",
                FlowableFailureCodes.DETAIL_DECISION_HIT_POLICY_VIOLATED, "decision1", "Full Decision", (String) null);
        assertNotFailedWithoutStrictMode("decision1", 5);
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void violatedHitPolicyWithoutStrictMode() {
        assertNotFailedWithoutStrictMode("uniqueRuleIds", 9);
        assertNotFailedWithoutStrictMode("anyRuleIds", 2);
    }

    @Test
    @DmnDeployment(resources = "org/flowable/dmn/engine/test/runtime/HitPolicyCollectTest.collectHitPolicyWithAggregatorMultipleOutputs.dmn")
    void aggregationWithMultipleOutputs() {
        assertDecisionFailure(execute("decision1", 5), "HitPolicy: COLLECT has aggregation: SUM and multiple outputs. This is not supported",
                FlowableFailureCodes.DETAIL_DECISION_UNSUPPORTED_CONFIGURATION, "decision1", "Full Decision", (String) null);
    }

    @Test
    @DmnDeployment(resources = "org/flowable/dmn/engine/test/runtime/HitPolicyCollectTest.collectHitPolicyWithAggregatorWrongOutputType.dmn")
    void aggregationWithWrongOutputType() {
        assertDecisionFailure(execute("decision1", 5), "HitPolicy: COLLECT has aggregation: MAX needs output type number",
                FlowableFailureCodes.DETAIL_DECISION_UNSUPPORTED_CONFIGURATION, "decision1", "Full Decision", (String) null);
    }

    @Test
    @DmnDeployment(resources = DECISIONS)
    void unknownHitPolicy() {
        RuleEngineExecutor ruleEngineExecutor = dmnEngineConfiguration.getRuleEngineExecutor();
        Map<String, AbstractHitPolicy> originalBehaviors = ruleEngineExecutor.getHitPolicyBehaviors();
        Map<String, AbstractHitPolicy> behaviors = new HashMap<>(originalBehaviors);
        behaviors.remove("UNIQUE");
        ruleEngineExecutor.setHitPolicyBehaviors(behaviors);
        try {
            assertDecisionFailure(execute("uniqueRuleIds", 9), "HitPolicy behavior: UNIQUE not configured",
                    FlowableFailureCodes.DETAIL_DECISION_UNSUPPORTED_CONFIGURATION, "uniqueRuleIds", "Unique with rule ids", (String) null);
        } finally {
            ruleEngineExecutor.setHitPolicyBehaviors(originalBehaviors);
        }
    }

    protected DecisionExecutionAuditContainer execute(String decisionKey, int inputVariable) {
        return execute(decisionKey, Collections.singletonMap("inputVariable1", inputVariable));
    }

    protected DecisionExecutionAuditContainer execute(String decisionKey, FailingBean bean) {
        return execute(decisionKey, Map.of("inputVariable1", 5, "testBean", bean));
    }

    protected DecisionExecutionAuditContainer execute(String decisionKey, Map<String, Object> variables) {
        return ruleService.createExecuteDecisionBuilder()
                .decisionKey(decisionKey)
                .variables(new HashMap<>(variables))
                .executeWithAuditTrail();
    }

    protected void assertExpressionFailure(DecisionExecutionAuditContainer result, String detailCode, String decisionKey, String decisionName,
            String elementId, String elementName) {
        assertThat(result.isFailed()).isTrue();
        assertThat(result.getDecisionResult()).isEmpty();
        assertFailure(result, FlowableFailureCodes.EXPRESSION_FAILED, detailCode, decisionKey, decisionName, elementId);
        assertThat(((FlowableException) result.getException()).getFailureDetails().get(0).getElement().getName()).isEqualTo(elementName);
    }

    protected void assertDecisionFailure(DecisionExecutionAuditContainer result, String message, String detailCode, String decisionKey,
            String decisionName, String... elementIds) {
        assertThat(result.isFailed()).isTrue();
        assertThat(result.getDecisionResult()).isEmpty();
        assertThat(result.getExceptionMessage()).isEqualTo(message);
        assertThat(result.getException()).hasMessage(message).hasNoCause();
        assertFailure(result, FlowableFailureCodes.DECISION_FAILED, detailCode, decisionKey, decisionName, elementIds);
        assertThat(((FlowableException) result.getException()).getFailureDetails())
                .extracting(FlowableFailureDetail::getMessage)
                .containsOnly(message);
    }

    protected void assertFailure(DecisionExecutionAuditContainer result, String failureCode, String detailCode, String decisionKey,
            String decisionName, String... elementIds) {
        assertThat(result.getException()).isExactlyInstanceOf(FlowableIllegalStateException.class);
        FlowableException exception = (FlowableException) result.getException();
        assertThat(exception.getFailureCode()).isEqualTo(failureCode);
        assertThat(exception.getFailureDetails())
                .extracting(detail -> detail.getElement() != null ? detail.getElement().getId() : null)
                .containsExactly(elementIds);
        assertThat(exception.getFailureDetails()).allSatisfy(detail -> {
            assertThat(detail.getCode()).isEqualTo(detailCode);
            assertThat(detail.getDefinition().getId()).isNull();
            assertThat(detail.getDefinition().getKey()).isEqualTo(decisionKey);
            assertThat(detail.getDefinition().getName()).isEqualTo(decisionName);
            assertThat(detail.getDefinition().getType()).isEqualTo("dmn");
        });
    }

    protected void assertNoFailure(DecisionExecutionAuditContainer result, Throwable rootCause) {
        assertThat(result.getException())
                .isExactlyInstanceOf(FlowableDmnExpressionException.class)
                .rootCause()
                .isSameAs(rootCause);
        FlowableException exception = (FlowableException) result.getException();
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    protected void assertNotFailedWithoutStrictMode(String decisionKey, int inputVariable) {
        dmnEngineConfiguration.setStrictMode(false);
        try {
            DecisionExecutionAuditContainer result = execute(decisionKey, inputVariable);
            assertThat(result.isFailed()).isFalse();
            assertThat(result.getException()).isNull();
            assertThat(result.getValidationMessage()).isNotNull();
            assertThat(result.getDecisionResult()).isNotEmpty();
        } finally {
            dmnEngineConfiguration.setStrictMode(true);
        }
    }

    public static class FailingBean {

        protected final RuntimeException exception;

        public FailingBean(RuntimeException exception) {
            this.exception = exception;
        }

        public boolean fail() {
            throw exception;
        }
    }

    public static class NumberBean {

        public Integer fail() {
            return 5;
        }
    }

    public static class TestBusinessError extends BusinessError {

        private static final long serialVersionUID = 1L;

        public TestBusinessError(String message) {
            super("errorCode", message);
        }

        @Override
        public void addAdditionalData(String name, Object value) {
            throw new UnsupportedOperationException();
        }
    }
}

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
package org.flowable.cmmn.test.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;

import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.engine.delegate.CmmnFault;
import org.flowable.cmmn.engine.impl.cfg.StandaloneInMemCmmnEngineConfiguration;
import org.flowable.cmmn.engine.impl.failure.CmmnFailureDetailEnhancer;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.cmmn.test.FlowableCmmnTestCase;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.common.engine.impl.scripting.FlowableScriptEvaluationException;
import org.flowable.common.engine.impl.scripting.JSR223FlowableScriptEngine;
import org.flowable.common.engine.impl.scripting.ScriptingEngines;
import org.junit.jupiter.api.Test;

class ScriptFailureTest extends FlowableCmmnTestCase {

    @Test
    @CmmnDeployment
    void scriptThrowsIllegalArgument() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("IBAN missing");
        assertScriptInvocationFailed(exception, "IBAN missing");
    }

    @Test
    @CmmnDeployment
    void scriptCallsApiThatThrowsNotFound() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessage("Could not find task entity for id unknownTask");
        assertScriptInvocationFailed(exception, "Could not find task entity for id unknownTask");
    }

    @Test
    @CmmnDeployment
    void javaScriptCallsApiThatThrowsNotFound() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessage("Could not find task entity for id unknownTask");
        assertScriptInvocationFailed(exception, "Could not find task entity for id unknownTask");
    }

    @Test
    @CmmnDeployment(resources = {
            "org/flowable/cmmn/test/task/ScriptFailureTest.scriptStartsCase.cmmn",
            "org/flowable/cmmn/test/task/ScriptFailureTest.childWithUnknownProperty.cmmn"
    })
    void scriptStartsCaseWithFailingExpression() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getMessage()).contains("Unknown property used in expression: ${missing.total}");
        assertFailure(exception, FlowableFailureCodes.EXPRESSION_FAILED, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY);
        assertChildLocation(exception);
    }

    @Test
    @CmmnDeployment(resources = {
            "org/flowable/cmmn/test/task/ScriptFailureTest.scriptStartsCase.cmmn",
            "org/flowable/cmmn/test/task/ScriptFailureTest.childWithBean.cmmn"
    })
    void scriptStartsCaseWithExpressionThatThrowsIllegalArgument() {
        FlowableException exception = startAndCatch(new FailingBean(new FlowableIllegalArgumentException("Wrong amount")));

        // The failure of the expression is kept instead of its root cause
        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getMessage()).contains("Error while evaluating expression: ${failingBean.fail()}", "Wrong amount");
        assertFailure(exception, FlowableFailureCodes.EXPRESSION_FAILED, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Wrong amount");
        assertChildLocation(exception);
    }

    @Test
    @CmmnDeployment
    void unhandledBusinessErrorFromScript() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(CmmnFault.class)
                .hasMessage("Error from script");
        assertFailure(exception, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Error from script");
        assertScriptLocation(exception);
    }

    @Test
    @CmmnDeployment(resources = {
            "org/flowable/cmmn/test/task/ScriptFailureTest.scriptStartsCase.cmmn",
            "org/flowable/cmmn/test/task/ScriptFailureTest.childWithBean.cmmn"
    })
    void unhandledBusinessErrorFromCaseStartedByScriptPointsToTheChild() {
        FlowableException exception = startAndCatch(new FailingBean(new CmmnFault("childError", "Error from child")));

        assertThat(exception)
                .isExactlyInstanceOf(CmmnFault.class)
                .hasMessage("Error from child");
        assertFailure(exception, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Error from child");
        assertChildLocation(exception);
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/task/ScriptFailureTest.scriptCallsBean.cmmn")
    void failureWithinScriptIsKeptInsteadOfItsRootCause() {
        FlowableIllegalStateException failure = new FlowableIllegalStateException("Expression failed",
                new FlowableIllegalArgumentException("Wrong amount"));
        FlowableFailureDetail detail = new FlowableFailureDetail(FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, "Wrong amount");
        failure.setFailureCode(FlowableFailureCodes.EXPRESSION_FAILED);
        failure.setFailureDetails(List.of(detail));

        FlowableException exception = startAndCatch(new FailingBean(failure));

        assertThat(exception).isSameAs(failure);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(exception.getFailureDetails()).containsExactly(detail);
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/task/ScriptFailureTest.scriptCallsBean.cmmn")
    void failureWithinScriptIsCopiedToTheBusinessError() {
        CmmnFault originalFault = new CmmnFault("childError", "Error from child");
        CmmnFault unhandledFault = new CmmnFault("childError", "Not handled in child");
        unhandledFault.initCause(originalFault);
        FlowableFailureDetail detail = new FlowableFailureDetail(FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED, "Error from child");
        unhandledFault.setFailureCode(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        unhandledFault.setFailureDetails(List.of(detail));

        FlowableException exception = startAndCatch(new FailingBean(unhandledFault));

        assertThat(exception).isSameAs(originalFault);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails()).containsExactly(detail);
    }

    @Test
    @CmmnDeployment
    void scriptBug() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableScriptEvaluationException.class)
                .hasRootCauseInstanceOf(NullPointerException.class);
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    @Test
    void enhancerIsSetOnDefaultScriptingEngines() {
        assertThat(cmmnEngineConfiguration.getScriptingEngines().getFailureDetailEnhancer()).isInstanceOf(CmmnFailureDetailEnhancer.class);
    }

    @Test
    void enhancerIsSetOnCustomScriptingEngines() {
        ScriptingEngines scriptingEngines = new ScriptingEngines(new JSR223FlowableScriptEngine(), null);
        initScriptingEngines(scriptingEngines);

        assertThat(scriptingEngines.getFailureDetailEnhancer()).isInstanceOf(CmmnFailureDetailEnhancer.class);
        assertThat(scriptingEngines.getDefaultTraceEnhancer()).isNull();
    }

    @Test
    void customEnhancerIsNotReplaced() {
        FailureDetailEnhancer customEnhancer = (detail, variableContainer) -> { };
        ScriptingEngines scriptingEngines = new ScriptingEngines(new JSR223FlowableScriptEngine(), null);
        scriptingEngines.setFailureDetailEnhancer(customEnhancer);
        initScriptingEngines(scriptingEngines);

        assertThat(scriptingEngines.getFailureDetailEnhancer()).isSameAs(customEnhancer);
    }

    protected void initScriptingEngines(ScriptingEngines customScriptingEngines) {
        // The method of the configuration is protected
        new StandaloneInMemCmmnEngineConfiguration() {

            @Override
            protected void initScriptingEngines() {
                setScriptingEngines(customScriptingEngines);
                initFailureDetailEnhancer();
                super.initScriptingEngines();
            }
        }.initScriptingEngines();
    }

    protected FlowableException startAndCatch(FailingBean failingBean) {
        return catchThrowableOfType(FlowableException.class, () -> cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("scriptCase")
                .transientVariable("failingBean", failingBean)
                .start());
    }

    protected void assertScriptInvocationFailed(FlowableException exception, String message) {
        assertFailure(exception, FlowableFailureCodes.SCRIPT_FAILED, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo(message);
        assertThat(exception.getFailureDetails().get(0).getLine()).isNull();
        assertScriptLocation(exception);
    }

    protected void assertFailure(FlowableException exception, String failureCode, String detailCode) {
        assertThat(exception.getFailureCode()).isEqualTo(failureCode);
        assertThat(exception.getFailureDetails()).extracting(FlowableFailureDetail::getCode).containsExactly(detailCode);
    }

    protected void assertScriptLocation(FlowableException exception) {
        assertLocation(exception, "scriptCase", "Script case", "scriptTask", "Run script");
    }

    protected void assertChildLocation(FlowableException exception) {
        assertLocation(exception, "childCase", "Child case", "childTask", "Child task");
    }

    protected void assertLocation(FlowableException exception, String key, String name, String elementId, String elementName) {
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        CaseDefinition definition = cmmnRepositoryService.createCaseDefinitionQuery().caseDefinitionKey(key).singleResult();
        assertThat(detail.getDefinition().getId()).isEqualTo(definition.getId());
        assertThat(detail.getDefinition().getKey()).isEqualTo(key);
        assertThat(detail.getDefinition().getName()).isEqualTo(name);
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.CMMN);
        assertThat(detail.getElement().getId()).isEqualTo(elementId);
        assertThat(detail.getElement().getName()).isEqualTo(elementName);
    }

    public static class FailingBean {

        protected final FlowableException exception;

        public FailingBean(FlowableException exception) {
            this.exception = exception;
        }

        public void fail() {
            throw exception;
        }
    }
}

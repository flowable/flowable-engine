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
package org.flowable.engine.test.bpmn.scripttask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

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
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.flowable.engine.impl.failure.ProcessFailureDetailEnhancer;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.test.Deployment;
import org.junit.jupiter.api.Test;

class ScriptFailureTest extends PluggableFlowableTestCase {

    @Test
    @Deployment
    void scriptThrowsIllegalArgument() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("IBAN missing");
        assertScriptInvocationFailed(exception, "IBAN missing");
    }

    @Test
    @Deployment
    void failingScriptInExecutionListener() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalArgumentException.class);
        assertFailure(exception, FlowableFailureCodes.SCRIPT_FAILED, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED);
        assertLocation(exception, "scriptProcess", "Script process", "review", "Review");
    }

    @Test
    @Deployment
    void failingScriptInCondition() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalArgumentException.class);
        assertFailure(exception, FlowableFailureCodes.SCRIPT_FAILED, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED);
        // A script is evaluated with the execution, which is at the gateway
        assertLocation(exception, "scriptProcess", "Script process", "decide", "Decide");
    }

    @Test
    @Deployment
    void scriptCallsApiThatThrowsNotFound() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessage("Cannot find task with id unknownTask");
        assertScriptInvocationFailed(exception, "Cannot find task with id unknownTask");
    }

    @Test
    @Deployment
    void javaScriptCallsApiThatThrowsNotFound() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableObjectNotFoundException.class)
                .hasMessage("Cannot find task with id unknownTask");
        assertScriptInvocationFailed(exception, "Cannot find task with id unknownTask");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.scriptStartsProcess.bpmn20.xml",
            "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.childWithUnknownProperty.bpmn20.xml"
    })
    void scriptStartsProcessWithFailingExpression() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getMessage()).contains("Unknown property used in expression: ${missing.total}");
        assertFailure(exception, FlowableFailureCodes.EXPRESSION_FAILED, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY);
        assertChildLocation(exception);
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.scriptStartsProcess.bpmn20.xml",
            "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.childWithBean.bpmn20.xml"
    })
    void scriptStartsProcessWithExpressionThatThrowsIllegalArgument() {
        FlowableException exception = startAndCatch(new FailingBean(new FlowableIllegalArgumentException("Wrong amount")));

        // The failure of the expression is kept instead of its root cause
        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getMessage()).contains("Error while evaluating expression: ${failingBean.fail()}", "Wrong amount");
        assertFailure(exception, FlowableFailureCodes.EXPRESSION_FAILED, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Wrong amount");
        assertChildLocation(exception);
    }

    @Test
    @Deployment
    void unhandledBusinessErrorFromScript() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode 'scriptError', neither in same process nor in parent process");
        assertFailure(exception, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Error from script");
        assertScriptLocation(exception);
    }

    @Test
    @Deployment
    void unhandledBusinessErrorFromScriptInCondition() {
        FlowableException exception = startAndCatch(null);

        assertThat(exception)
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("Error from script");
        assertFailure(exception, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Error from script");
        assertLocation(exception, "scriptProcess", "Script process", "conditionalFlow", "Approved");
    }

    @Test
    @Deployment(resources = {
            "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.scriptStartsProcess.bpmn20.xml",
            "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.childWithBean.bpmn20.xml"
    })
    void unhandledBusinessErrorFromProcessStartedByScriptPointsToTheChild() {
        FlowableException exception = startAndCatch(new FailingBean(new BpmnError("childError", "Error from child")));

        assertThat(exception)
                .isExactlyInstanceOf(BpmnError.class)
                .hasMessage("No catching boundary event found for error with errorCode 'childError', neither in same process nor in parent process");
        assertFailure(exception, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
        assertThat(exception.getFailureDetails().get(0).getMessage()).isEqualTo("Error from child");
        assertChildLocation(exception);
    }

    @Test
    @Deployment
    void businessErrorOfApiCalledFromJavaScriptIsCaught() {
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("scriptProcess")
                .transientVariable("failingBean", new FailingBean(new BpmnError("scriptError", "Error from bean")))
                .start();

        assertThat(taskService.createTaskQuery().singleResult().getTaskDefinitionKey()).isEqualTo("afterError");
    }

    @Test
    @Deployment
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
        assertThat(processEngineConfiguration.getScriptingEngines().getFailureDetailEnhancer()).isInstanceOf(ProcessFailureDetailEnhancer.class);
    }

    @Test
    void enhancerIsSetOnCustomScriptingEngines() {
        ScriptingEngines scriptingEngines = new ScriptingEngines(new JSR223FlowableScriptEngine(), null);
        initScriptingEngines(scriptingEngines);

        assertThat(scriptingEngines.getFailureDetailEnhancer()).isInstanceOf(ProcessFailureDetailEnhancer.class);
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

    protected void initScriptingEngines(ScriptingEngines scriptingEngines) {
        StandaloneInMemProcessEngineConfiguration configuration = new StandaloneInMemProcessEngineConfiguration();
        configuration.setScriptingEngines(scriptingEngines);
        configuration.initFailureDetailEnhancer();
        configuration.initScriptingEngines();
    }

    protected FlowableException startAndCatch(FailingBean failingBean) {
        return catchThrowableOfType(FlowableException.class, () -> runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("scriptProcess")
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
        assertLocation(exception, "scriptProcess", "Script process", "scriptTask", "Run script");
    }

    protected void assertChildLocation(FlowableException exception) {
        assertLocation(exception, "childProcess", "Child process", "childTask", "Child task");
    }

    protected void assertLocation(FlowableException exception, String key, String name, String elementId, String elementName) {
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        ProcessDefinition definition = repositoryService.createProcessDefinitionQuery().processDefinitionKey(key).singleResult();
        assertThat(detail.getDefinition().getId()).isEqualTo(definition.getId());
        assertThat(detail.getDefinition().getKey()).isEqualTo(key);
        assertThat(detail.getDefinition().getName()).isEqualTo(name);
        assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.BPMN);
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

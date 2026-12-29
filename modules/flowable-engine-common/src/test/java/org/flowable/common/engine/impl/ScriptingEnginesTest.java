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
package org.flowable.common.engine.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.entry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.common.engine.impl.scripting.CompositeScriptTraceListener;
import org.flowable.common.engine.impl.scripting.FlowableScriptEvaluationException;
import org.flowable.common.engine.impl.scripting.FlowableScriptEvaluationRequest;
import org.flowable.common.engine.impl.scripting.FlowableScriptException;
import org.flowable.common.engine.impl.scripting.JSR223FlowableScriptEngine;
import org.flowable.common.engine.impl.scripting.MapResolver;
import org.flowable.common.engine.impl.scripting.ResolverFactory;
import org.flowable.common.engine.impl.scripting.ScriptBindingsFactory;
import org.flowable.common.engine.impl.scripting.ScriptEngineRequest;
import org.flowable.common.engine.impl.scripting.ScriptEvaluation;
import org.flowable.common.engine.impl.scripting.ScriptTrace;
import org.flowable.common.engine.impl.scripting.ScriptTraceListener;
import org.flowable.common.engine.impl.scripting.ScriptingEngines;
import org.flowable.variable.api.delegate.VariableScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ScriptingEnginesTest {

    List<ResolverFactory> resolverFactories;
    ScriptingEngines engines;

    @BeforeEach
    public void init() {
        resolverFactories = new ArrayList<>();
        ScriptBindingsFactory factory = new ScriptBindingsFactory(null, resolverFactories);

        engines = new ScriptingEngines(new JSR223FlowableScriptEngine(), factory);
    }

    @AfterEach
    public void cleanup() {
        resolverFactories.clear();
    }

    @Test
    public void expectVariableResolvedFromResolverFactory() {
        // GIVEN
        MapResolver factoryMapResolver = new MapResolver().put("myBean", new MyBean());
        ResolverFactory resolverFactory = (config, variableScope, ignored) -> factoryMapResolver;
        resolverFactories.add(resolverFactory);
        String script = "myBean.setBar('setInScript'); myBean";


        ScriptEngineRequest request = ScriptEngineRequest.builder()
                .script(script)
                .language("JavaScript")
                .scopeContainer(VariableScope.empty())
                .build();
        // WHEN
        Object scriptResult = engines.evaluate(request).getResult();

        // THEN
        assertThat(scriptResult).isInstanceOfSatisfying(MyBean.class, result -> {
            assertThat(result.getBar()).isEqualTo("setInScript");
        });
    }

    @Test
    public void expectVariableResolvedFromAdditionalResolver() {
        // GIVEN
        MapResolver resolver = new MapResolver().put("myBean", new MyBean());
        String script = "myBean.setBar('setInScript'); myBean";

        ScriptEngineRequest request = ScriptEngineRequest.builder()
                .script(script)
                .language("JavaScript")
                .scopeContainer(VariableScope.empty())
                .additionalResolver(resolver)
                .build();

        // WHEN
        Object scriptResult = engines.evaluate(request).getResult();

        // THEN
        assertThat(scriptResult).isInstanceOfSatisfying(MyBean.class, result -> {
            assertThat(result.getBar()).isEqualTo("setInScript");
        });
    }

    @Test
    public void expectVariableResolvedFromAdditionalResolverTakesPrecedence() {
        // GIVEN
        MyBean myBeanResolverFactory = new MyBean();

        MapResolver factoryMapResolver = new MapResolver().put("myBean", new MyBean());
        ResolverFactory resolverFactory = (config, variableScope, ignored) -> factoryMapResolver;
        resolverFactories.add(resolverFactory);

        MyBean myBeanAdditionalResolver = new MyBean();
        MapResolver resolver = new MapResolver().put("myBean", myBeanAdditionalResolver);

        String script = "myBean.setBar('setInScript'); myBean";

        ScriptEngineRequest request = ScriptEngineRequest.builder()
                .script(script)
                .language("JavaScript")
                .scopeContainer(VariableScope.empty())
                .additionalResolver(resolver)
                .build();

        // WHEN
        Object scriptResult = engines.evaluate(request).getResult();

        // THEN
        assertThat(scriptResult).isInstanceOfSatisfying(MyBean.class, result -> {
            assertThat(result).isSameAs(myBeanAdditionalResolver);
            assertThat(result).isNotSameAs(myBeanResolverFactory);
            assertThat(result.getBar()).isEqualTo("setInScript");
        });
        assertThat(myBeanResolverFactory.getBar()).isNull();
    }

    @Test
    public void expectScriptTraceEnhancersAreAppliedInCaseOfException() {
        String script = "throw Error('MyError')";
        engines.setDefaultTraceEnhancer(trace -> trace.addTraceTag("global", "foo"));

        ScriptEngineRequest request = ScriptEngineRequest.builder()
                .script(script)
                .language("JavaScript")
                .traceEnhancer(trace -> trace.addTraceTag("requestSpecific", "bar"))
                .build();
        assertThatThrownBy(() -> engines.evaluate(request))
                .isInstanceOfSatisfying(FlowableScriptEvaluationException.class, ex -> {
                    ScriptTrace errorTrace = ex.getErrorTrace();
                    assertThat(errorTrace.getTraceTags()).containsExactly(entry("global", "foo"), entry("requestSpecific", "bar"));
                    assertThat(ex.getMessage()).contains("MyError", "global=foo", "requestSpecific=bar");
                });
    }

    @Test
    public void expectScriptTraceEnhancersAreAppliedForErrorTraceListenerAndCalledForErrorsOnlyByDefault() {
        // GIVEN
        engines.setDefaultTraceEnhancer(trace -> trace.addTraceTag("global", "foo"));
        List<ScriptTrace> capturedTrace = new LinkedList<>();
        engines.setScriptErrorListener(trace -> capturedTrace.add(trace));

        // WHEN
        ScriptEngineRequest errorRequest = ScriptEngineRequest.builder()
                .script("throw Error('MyError');")
                .language("JavaScript")
                .traceEnhancer(trace -> trace.addTraceTag("requestSpecific", "bar"))
                .build();
        assertThatThrownBy(() -> engines.evaluate(errorRequest)).isInstanceOf(FlowableScriptEvaluationException.class);

        ScriptEngineRequest successRequest = ScriptEngineRequest.builder()
                .script("var foo = 'bar';")
                .language("JavaScript")
                .traceEnhancer(trace -> trace.addTraceTag("requestSpecific", "bar"))
                .build();
        engines.evaluate(successRequest);

        // THEN
        assertThat(capturedTrace).describedAs("expected only error request to have been captured")
                .singleElement().satisfies(c -> {
                    assertThat(c.getTraceTags()).containsExactly(entry("global", "foo"), entry("requestSpecific", "bar"));
                    assertThat(c.getException()).isNotNull();
                    assertThat(c.hasException()).isTrue();
                });
    }

    @Test
    public void expectScriptTraceEnhancersAreAppliedForErrorTraceListenerAndCapturesAll() {
        // GIVEN
        engines.setDefaultTraceEnhancer(trace -> trace.addTraceTag("global", "foo"));
        List<ScriptTrace> capturedTrace = new LinkedList<>();
        ScriptTraceListener listener = scriptTrace -> capturedTrace.add(scriptTrace);
        engines.setScriptErrorListener(listener);
        engines.setScriptSuccessListener(listener);

        // WHEN
        ScriptEngineRequest errorRequest = ScriptEngineRequest.builder()
                .script("throw Error('MyError');")
                .language("JavaScript")
                .traceEnhancer(trace -> trace.addTraceTag("requestSpecific", "bar"))
                .build();
        assertThatThrownBy(() -> engines.evaluate(errorRequest)).isInstanceOf(FlowableScriptEvaluationException.class);

        ScriptEngineRequest successRequest = ScriptEngineRequest.builder()
                .script("var foo = 'bar';")
                .language("JavaScript")
                // Note no additional enhancer in request
                .build();
        engines.evaluate(successRequest);

        // THEN
        assertThat(capturedTrace).hasSize(2);
        assertThat(capturedTrace.get(0)).satisfies(c -> {
            assertThat(c.getTraceTags()).containsExactly(entry("global", "foo"), entry("requestSpecific", "bar"));
            assertThat(c.getException()).isNotNull();
            assertThat(c.hasException()).isTrue();
        });

        assertThat(capturedTrace.get(1)).satisfies(c -> {
            assertThat(c.getTraceTags()).containsExactly(entry("global", "foo"));
            assertThat(c.getException()).isNull();
            assertThat(c.hasException()).isFalse();
        });
    }

    @Test
    public void epxectCompoundTraceListenerAppendsAll() {
        // GIVEN
        engines.setDefaultTraceEnhancer(trace -> trace.addTraceTag("global", "foo"));
        List<ScriptTrace> capturedTrace = new LinkedList<>();
        ScriptTraceListener listener = scriptTrace -> capturedTrace.add(scriptTrace);
        engines.setScriptErrorListener(new CompositeScriptTraceListener(Arrays.asList(listener, listener)));
        engines.setScriptSuccessListener(new CompositeScriptTraceListener(Arrays.asList(listener, listener)));

        // WHEN
        ScriptEngineRequest errorRequest = ScriptEngineRequest.builder()
                .script("throw Error('MyError');")
                .language("JavaScript")
                .build();
        assertThatThrownBy(() -> engines.evaluate(errorRequest)).isInstanceOf(FlowableScriptEvaluationException.class);

        ScriptEngineRequest successRequest = ScriptEngineRequest.builder()
                .script("var foo = 'bar';")
                .language("JavaScript")
                // Note no additional enhancer in request
                .build();
        engines.evaluate(successRequest);

        // THEN
        assertThat(capturedTrace).hasSize(4);
        assertThat(capturedTrace.get(0)).satisfies(c -> {
            assertThat(c.getException()).isNotNull();
            assertThat(c.hasException()).isTrue();
        });

        assertThat(capturedTrace.get(2)).satisfies(c -> {
            assertThat(c.getException()).isNull();
            assertThat(c.hasException()).isFalse();
        });
    }

    @Test
    void scriptEngineProvidedFailure() {
        FlowableScriptException scriptException = new FlowableScriptException("Script failed for john@acme.com");
        scriptException.setFailureDetailCode(FlowableFailureCodes.DETAIL_SCRIPT_ERROR);
        scriptException.setFailureMessage("IBAN missing");
        scriptException.setLine(2);
        scriptException.setColumn(14);

        FlowableException exception = evaluateAndCatch(scriptException);

        assertThat(exception)
                .isExactlyInstanceOf(FlowableScriptEvaluationException.class)
                .hasMessage("custom script evaluation failed: 'Script failed for john@acme.com'")
                .hasCause(scriptException);
        assertScriptFailed(exception, FlowableFailureCodes.DETAIL_SCRIPT_ERROR, "IBAN missing", 2, 14);
    }

    @Test
    void scriptEngineProvidedFailureWithoutMessage() {
        FlowableScriptException scriptException = new FlowableScriptException("Script failed for john@acme.com");
        scriptException.setFailureDetailCode(FlowableFailureCodes.DETAIL_SCRIPT_SYNTAX);

        FlowableException exception = evaluateAndCatch(scriptException);

        assertScriptFailed(exception, FlowableFailureCodes.DETAIL_SCRIPT_SYNTAX, "Error evaluating custom script", null, null);
    }

    @Test
    void scriptEngineWithoutFailureInformation() {
        FlowableException exception = evaluateAndCatch(new FlowableScriptException("Script failed"));

        assertThat(exception)
                .isExactlyInstanceOf(FlowableScriptEvaluationException.class)
                .hasMessage("custom script evaluation failed: 'Script failed'");
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    @Test
    void scriptEngineProvidedFailureWithoutDetailCode() {
        FlowableScriptException scriptException = new FlowableScriptException("Script failed");
        scriptException.setFailureMessage("IBAN missing");
        scriptException.setLine(2);
        scriptException.setColumn(14);

        FlowableException exception = evaluateAndCatch(scriptException);

        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    @Test
    void messageOfClientExceptionIsUsed() {
        FlowableException cause = new FlowableIllegalArgumentException("IBAN missing");

        FlowableException exception = evaluateAndCatch(new FlowableScriptException("Script failed", cause));

        assertThat(exception).isSameAs(cause).hasMessage("IBAN missing");
        assertScriptFailed(exception, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "IBAN missing", null, null);
    }

    @Test
    void clientExceptionWithoutMessageHasGenericDetailMessage() {
        assertScriptFailed(evaluateAndCatch(new FlowableScriptException("Script failed", new FlowableIllegalArgumentException(null))),
                FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "Error evaluating custom script", null, null);
        assertScriptFailed(evaluateAndCatch(new FlowableScriptException("Script failed", new FlowableIllegalArgumentException(""))),
                FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "Error evaluating custom script", null, null);
    }

    @Test
    void messageOfUnexpectedExceptionIsNotExposed() {
        FlowableException cause = new FlowableException("Could not connect to jdbc:db2://internal");

        FlowableException exception = evaluateAndCatch(new FlowableScriptException("Script failed", cause));

        assertThat(exception).isSameAs(cause).hasMessage("Could not connect to jdbc:db2://internal");
        assertScriptFailed(exception, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "Error evaluating custom script", null, null);
    }

    @Test
    void existingFailureIsKeptInsteadOfItsRootCause() {
        FlowableException failure = new FlowableException("Expression failed", new FlowableIllegalArgumentException("Wrong amount"));
        FlowableFailureDetail detail = new FlowableFailureDetail(FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, "Wrong amount");
        failure.setFailureCode(FlowableFailureCodes.EXPRESSION_FAILED);
        failure.setFailureDetails(List.of(detail));

        FlowableException exception = evaluateAndCatch(new FlowableScriptException("Script failed", new RuntimeException(failure)));

        assertThat(exception).isSameAs(failure);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(exception.getFailureDetails()).containsExactly(detail);
    }

    @Test
    void existingFailureCodeWithoutDetailsGetsTheDetails() {
        FlowableException cause = new FlowableIllegalArgumentException("IBAN missing");
        cause.setFailureCode("CUSTOM");

        FlowableException exception = evaluateAndCatch(new FlowableScriptException("Script failed", cause));

        assertThat(exception).isSameAs(cause);
        assertThat(exception.getFailureCode()).isEqualTo("CUSTOM");
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getMessage)
                .containsExactly(tuple(FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "IBAN missing"));
    }

    @Test
    void locationInTheScriptIsUsedForUnwrappedException() {
        FlowableException cause = new FlowableIllegalArgumentException("IBAN missing");
        FlowableScriptException location = new FlowableScriptException("Thrown by the script");
        location.setLine(3);
        location.setColumn(7);
        cause.addSuppressed(location);

        FlowableException exception = evaluateAndCatch(cause);

        assertThat(exception).isSameAs(cause);
        assertScriptFailed(exception, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "IBAN missing", 3, 7);
    }

    @Test
    void businessErrorDoesNotGetFailure() {
        BusinessError error = new TestBusinessError();

        FlowableException exception = evaluateAndCatch(new FlowableScriptException("Script failed", error));

        assertThat(exception).isSameAs(error);
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    @Test
    void failureOfUnwrappedExceptionIsSetOnItsRootCause() {
        FlowableException rootCause = new FlowableIllegalArgumentException("root");
        FlowableException wrapper = new FlowableException("wrapper", rootCause);
        List<ScriptTrace> capturedTraces = new ArrayList<>();

        FlowableException exception = evaluateAndCatch(wrapper, capturedTraces::add);

        assertThat(exception).isSameAs(wrapper).hasMessage("wrapper");
        assertThat(exception.getFailureCode()).isNull();
        assertThat(exception.getFailureDetails()).isEmpty();
        assertScriptFailed(rootCause, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "root", null, null);
        assertThat(capturedTraces).isEmpty();
    }

    @Test
    void failureOfUnwrappedExceptionWithTechnicalRootCauseIsSetOnTheException() {
        FlowableException wrapper = new FlowableException("wrapper", new IllegalStateException("root"));

        FlowableException exception = evaluateAndCatch(wrapper);

        assertThat(exception).isSameAs(wrapper).hasMessage("wrapper");
        assertScriptFailed(exception, FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, "Error evaluating custom script", null, null);
    }

    @Test
    void unwrappedExceptionWithBusinessErrorAsRootCauseDoesNotGetFailure() {
        BusinessError error = new TestBusinessError();
        FlowableException wrapper = new FlowableException("wrapper", error);

        FlowableException exception = evaluateAndCatch(wrapper);

        assertThat(exception).isSameAs(wrapper);
        assertThat(exception.getFailureCode()).isNull();
        assertThat(error.getFailureCode()).isNull();
        assertThat(error.getFailureDetails()).isEmpty();
    }

    protected FlowableException evaluateAndCatch(Exception scriptException) {
        return evaluateAndCatch(scriptException, null);
    }

    protected FlowableException evaluateAndCatch(Exception scriptException, ScriptTraceListener errorListener) {
        ScriptingEngines failingEngines = new ScriptingEngines(new FailingScriptEngine(scriptException),
                new ScriptBindingsFactory(null, resolverFactories));
        failingEngines.setScriptErrorListener(errorListener);
        failingEngines.setFailureDetailEnhancer((detail, variableContainer) -> {
            detail.setDefinition(new FlowableFailureDefinition("definitionId", "definitionKey", "Definition", "bpmn"));
            detail.setElement(new FlowableFailureElement("scriptTask", "Run script"));
        });

        ScriptEngineRequest request = ScriptEngineRequest.builder()
                .script("secretScript()")
                .language("custom")
                .scopeContainer(VariableScope.empty())
                .build();
        return catchThrowableOfType(FlowableException.class, () -> failingEngines.evaluate(request));
    }

    protected void assertScriptFailed(FlowableException exception, String detailCode, String message, Integer line, Integer column) {
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.SCRIPT_FAILED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(detailCode);
            assertThat(detail.getMessage()).isEqualTo(message);
            assertThat(detail.getLine()).isEqualTo(line);
            assertThat(detail.getColumn()).isEqualTo(column);
            assertThat(detail.getDefinition().getKey()).isEqualTo("definitionKey");
            assertThat(detail.getElement().getId()).isEqualTo("scriptTask");
        });
    }

    protected static class TestBusinessError extends BusinessError {

        protected TestBusinessError() {
            super("scriptError", "Error from script");
        }

        @Override
        public void addAdditionalData(String name, Object value) {
            throw new UnsupportedOperationException();
        }
    }

    protected static class FailingScriptEngine extends JSR223FlowableScriptEngine {

        protected final Exception exception;

        protected FailingScriptEngine(Exception exception) {
            this.exception = exception;
        }

        @Override
        public FlowableScriptEvaluationRequest createEvaluationRequest() {
            return new JavaScriptingFlowableScriptEvaluationRequest() {

                @Override
                public ScriptEvaluation evaluate() throws FlowableScriptException {
                    if (exception instanceof FlowableException flowableException) {
                        throw flowableException;
                    }
                    throw (FlowableScriptException) exception;
                }
            };
        }
    }

    public static class MyBean {

        protected String foo;
        protected String bar;

        public String getBar() {
            return bar;
        }

        public void setBar(String bar) {
            this.bar = bar;
        }

        public String getFoo() {
            return foo;
        }

        public void setFoo(String foo) {
            this.foo = foo;
        }
    }
}

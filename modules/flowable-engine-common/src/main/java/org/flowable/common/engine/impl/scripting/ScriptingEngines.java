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
package org.flowable.common.engine.impl.scripting;

import java.time.Duration;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.common.engine.impl.failure.FailureUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Manages and provides access to Flowable Scripting.
 *
 * @author Tom Baeyens
 * @author Joram Barrez
 * @author Frederik Heremans
 * @author Arthur Hupka-Merle
 * @see FlowableScriptEngine
 * @see JSR223FlowableScriptEngine
 */
public class ScriptingEngines {

    private static final Logger LOGGER = LoggerFactory.getLogger(ScriptingEngines.class);

    public static final String DEFAULT_SCRIPTING_LANGUAGE = "juel";
    public static final String GROOVY_SCRIPTING_LANGUAGE = "groovy";

    protected final FlowableScriptEngine scriptEngine;
    protected ScriptBindingsFactory scriptBindingsFactory;

    protected ScriptTraceEnhancer defaultTraceEnhancer;
    protected FailureDetailEnhancer failureDetailEnhancer;

    protected ScriptTraceListener scriptErrorListener = null;
    protected ScriptTraceListener scriptSuccessListener = null;

    public ScriptingEngines(FlowableScriptEngine scriptEngine, ScriptBindingsFactory scriptBindingsFactory) {
        this.scriptEngine = scriptEngine;
        this.scriptBindingsFactory = scriptBindingsFactory;
    }

    public ScriptEvaluation evaluate(ScriptEngineRequest request) {
        FlowableScriptEvaluationRequest evaluationRequest = scriptEngine.createEvaluationRequest()
                .language(request.getLanguage())
                .script(request.getScript())
                .scopeContainer(request.getScopeContainer())
                .inputVariableContainer(request.getInputVariableContainer())
                .resolver(getScriptBindingsFactory().createResolver(request));
        if (request.isStoreScriptVariables()) {
            evaluationRequest.storeScriptVariables();
        }

        long startNanos = System.nanoTime();
        try {
            ScriptEvaluation evaluationResult = evaluationRequest.evaluate();
            if (scriptSuccessListener != null) {
                DefaultScriptTrace scriptTrace = DefaultScriptTrace.successTrace(Duration.ofNanos(System.nanoTime() - startNanos), request);
                enhanceScriptTrace(request, scriptTrace);
                notifyScriptTraceListener(scriptSuccessListener, scriptTrace);
            }
            return evaluationResult;
        } catch (FlowableScriptException e) {
            DefaultScriptTrace scriptTrace = DefaultScriptTrace.errorTrace(Duration.ofNanos(System.nanoTime() - startNanos), request, e);
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("Caught exception evaluating script for {}. {}{}{}", request.getScopeContainer(), request.getLanguage(), System.lineSeparator(),
                        request.getScript());
            }
            enhanceScriptTrace(request, scriptTrace);
            if (scriptErrorListener != null) {
                notifyScriptTraceListener(scriptErrorListener, scriptTrace);
            }
            Throwable relevantFailure = FailureUtil.findRelevantFailure(e);
            if (relevantFailure instanceof FlowableException flowableException) {
                setInvocationFailure(flowableException, e, request);
                throw flowableException;
            }
            FlowableScriptEvaluationException evaluationException = new FlowableScriptEvaluationException(scriptTrace, e);
            if (e.getFailureDetailCode() != null) {
                setScriptFailure(evaluationException, e.getFailureDetailCode(), e.getFailureMessage(), e.getLine(), e.getColumn(), request);
            }
            throw evaluationException;
        } catch (FlowableException e) {
            // Some script engines, such as the JavaScript one, throw the exceptions of the code that is called by a script as they are,
            // and not as a FlowableScriptException. Without this catch block they would not have a failure code and location.
            // The exception itself is not replaced. The script tasks throw its relevant failure, therefore that one gets the failure code.
            Throwable relevantFailure = FailureUtil.findRelevantFailure(e);
            setInvocationFailure(relevantFailure instanceof FlowableException flowableException ? flowableException : e, e, request);
            throw e;
        }
    }

    /**
     * @param thrownException what the script engine has thrown, the exception itself or a wrapper of it
     */
    protected void setInvocationFailure(FlowableException exception, Throwable thrownException, ScriptEngineRequest request) {
        // A business error gets its failure when it is not handled
        if (!(exception instanceof BusinessError)) {
            // The message of an unexpected exception is technical and must not be exposed
            String message = FailureUtil.isClientException(exception) ? exception.getMessage() : null;
            FlowableFailureDetail detail = createScriptDetail(FlowableFailureCodes.DETAIL_SCRIPT_INVOCATION_FAILED, message, request);
            FailureUtil.setScriptLocation(detail, thrownException);
            FailureUtil.setFailureIfMissing(exception, FlowableFailureCodes.SCRIPT_FAILED, detail);
        }
    }

    protected void setScriptFailure(FlowableException exception, String detailCode, String message, Integer line, Integer column,
            ScriptEngineRequest request) {

        FlowableFailureDetail detail = createScriptDetail(detailCode, message, request);
        detail.setLine(line);
        detail.setColumn(column);
        FailureUtil.setFailureIfMissing(exception, FlowableFailureCodes.SCRIPT_FAILED, detail);
    }

    protected FlowableFailureDetail createScriptDetail(String detailCode, String message, ScriptEngineRequest request) {
        String detailMessage = StringUtils.isNotEmpty(message) ? message : "Error evaluating " + request.getLanguage() + " script";
        return FailureUtil.createDetail(detailCode, detailMessage, request.getScopeContainer(), failureDetailEnhancer);
    }

    protected void notifyScriptTraceListener(ScriptTraceListener listener, ScriptTrace scriptTrace) {
        try {
            listener.onScriptTrace(scriptTrace);
        } catch (Exception e) {
            LOGGER.warn("Exception while executing scriptTraceListener: {} with {}", listener, scriptTrace, e);
        }
    }

    protected void enhanceScriptTrace(ScriptEngineRequest request, DefaultScriptTrace scriptTrace) {
        if (defaultTraceEnhancer != null) {
            defaultTraceEnhancer.enhanceScriptTrace(scriptTrace);
        }
        if (request.getTraceEnhancer() != null) {
            request.getTraceEnhancer().enhanceScriptTrace(scriptTrace);
        }
    }

    public ScriptBindingsFactory getScriptBindingsFactory() {
        return scriptBindingsFactory;
    }

    public void setScriptBindingsFactory(ScriptBindingsFactory scriptBindingsFactory) {
        this.scriptBindingsFactory = scriptBindingsFactory;
    }

    public ScriptTraceEnhancer getDefaultTraceEnhancer() {
        return defaultTraceEnhancer;
    }

    public void setDefaultTraceEnhancer(ScriptTraceEnhancer defaultTraceEnhancer) {
        this.defaultTraceEnhancer = defaultTraceEnhancer;
    }

    public FailureDetailEnhancer getFailureDetailEnhancer() {
        return failureDetailEnhancer;
    }

    public void setFailureDetailEnhancer(FailureDetailEnhancer failureDetailEnhancer) {
        this.failureDetailEnhancer = failureDetailEnhancer;
    }

    public ScriptTraceListener getScriptErrorListener() {
        return scriptErrorListener;
    }

    public void setScriptErrorListener(ScriptTraceListener scriptErrorListener) {
        this.scriptErrorListener = scriptErrorListener;
    }

    public ScriptTraceListener getScriptSuccessListener() {
        return scriptSuccessListener;
    }

    public void setScriptSuccessListener(ScriptTraceListener scriptSuccessListener) {
        this.scriptSuccessListener = scriptSuccessListener;
    }

}

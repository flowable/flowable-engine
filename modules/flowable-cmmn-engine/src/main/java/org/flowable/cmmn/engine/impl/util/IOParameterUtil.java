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
package org.flowable.cmmn.engine.impl.util;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

import org.apache.commons.lang3.StringUtils;
import org.flowable.cmmn.engine.CmmnEngineConfiguration;
import org.flowable.cmmn.model.IOParameter;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.ExpressionManager;
import org.flowable.common.engine.impl.failure.FailureUtil;
import org.flowable.common.engine.impl.util.JsonUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * @author Filip Hrisafov
 */
public class IOParameterUtil {

    private static final Logger LOGGER = LoggerFactory.getLogger(IOParameterUtil.class);

    public static void processInParameters(List<IOParameter> inParameters, VariableContainer sourceContainer, VariableContainer targetContainer,
            ExpressionManager expressionManager) {
        processParameters(inParameters, sourceContainer, targetContainer::setVariable, targetContainer::setTransientVariable, expressionManager, "In");
    }

    public static void processInParameters(List<IOParameter> inParameters, VariableContainer sourceContainer, Map<String, Object> targetContainer,
            ExpressionManager expressionManager) {
        processParameters(inParameters, sourceContainer, targetContainer::put, targetContainer::put, expressionManager, "In");
    }

    public static void processOutParameters(List<IOParameter> outParameters, VariableContainer sourceContainer, VariableContainer targetContainer,
            ExpressionManager expressionManager) {
        processParameters(outParameters, sourceContainer, targetContainer::setVariable, targetContainer::setTransientVariable, expressionManager, "Out");
    }

    protected static void processParameters(List<IOParameter> parameters, VariableContainer sourceContainer, BiConsumer<String, Object> targetVariableConsumer,
            BiConsumer<String, Object> targetTransientVariableConsumer, ExpressionManager expressionManager, String parameterType) {
        if (parameters == null || parameters.isEmpty()) {
            return;
        }

        for (IOParameter parameter : parameters) {

            Object value;
            if (StringUtils.isNotEmpty(parameter.getSourceExpression())) {
                Expression expression = expressionManager.createExpression(parameter.getSourceExpression().trim());
                value = expression.getValue(sourceContainer);
            } else {
                value = sourceContainer.getVariable(parameter.getSource());
            }

            if (value != null) {
                value = JsonUtil.deepCopyIfJson(value);
            }

            String variableName = null;
            if (StringUtils.isNotEmpty(parameter.getTargetExpression())) {
                Expression expression = expressionManager.createExpression(parameter.getTargetExpression());

                Object variableNameValue = expression.getValue(sourceContainer);
                if (variableNameValue != null) {
                    variableName = variableNameValue.toString();
                } else {
                    LOGGER.warn("{} parameter target expression {} did not resolve to a variable name, this is most likely a programmatic error",
                            parameterType, parameter.getTargetExpression());
                }

            } else if (StringUtils.isNotEmpty(parameter.getTarget())) {
                variableName = parameter.getTarget();

            }

            // Apply type conversion if a target type (for in parameters) or source type (for out parameters) is specified
            String conversionType = null;
            if (StringUtils.isNotEmpty(parameter.getTargetType())) {
                conversionType = parameter.getTargetType();
            } else if (StringUtils.isNotEmpty(parameter.getSourceType())) {
                conversionType = parameter.getSourceType();
            }

            if (conversionType != null && value != null) {
                value = convertValue(value, conversionType, parameter, parameterType.toLowerCase(Locale.ROOT), sourceContainer,
                        CommandContextUtil.getCmmnEngineConfiguration());
            }

            if (parameter.isTransient()) {
                targetTransientVariableConsumer.accept(variableName, value);
            } else {
                targetVariableConsumer.accept(variableName, value);
            }
        }
    }

    /**
     * @param parameterType whether it is an in or an out parameter
     */
    public static Object convertValue(Object value, String conversionType, IOParameter parameter, String parameterType, VariableContainer sourceContainer,
            CmmnEngineConfiguration cmmnEngineConfiguration) {

        try {
            return cmmnEngineConfiguration.getVariableValueConversionHandler()
                    .convertValue(value, conversionType, cmmnEngineConfiguration.getVariableJsonMapper());
        } catch (FlowableException e) {
            String source = StringUtils.isNotEmpty(parameter.getSourceExpression()) ? parameter.getSourceExpression().trim() : parameter.getSource();
            String target = StringUtils.isNotEmpty(parameter.getTargetExpression()) ? parameter.getTargetExpression() : parameter.getTarget();
            throw FailureUtil.addModelContext(e, parameterType + " parameter with source '" + source + "' and target '" + target + "'", sourceContainer);
        }
    }
}

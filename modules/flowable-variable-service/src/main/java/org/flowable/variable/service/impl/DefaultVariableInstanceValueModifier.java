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
package org.flowable.variable.service.impl;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.util.JsonUtil;
import org.flowable.variable.api.persistence.entity.VariableInstance;
import org.flowable.variable.api.types.VariableType;
import org.flowable.variable.service.VariableServiceConfiguration;
import org.flowable.variable.service.impl.persistence.entity.VariableInstanceEntity;

/**
 * The default implementation of the {@link VariableInstanceValueModifier} interface for the Flowable Variable Service.
 * <p>
 * It implements the default lookup logic for variable types, setting and updating of values for variable instances.
 */
public class DefaultVariableInstanceValueModifier implements VariableInstanceValueModifier {

    /**
     * The maximum number of characters of the name of a persistent variable (the size of the {@code NAME_} column).
     */
    public static final int MAX_VARIABLE_NAME_LENGTH = 255;

    protected final VariableServiceConfiguration serviceConfiguration;

    public DefaultVariableInstanceValueModifier(VariableServiceConfiguration serviceConfiguration) {
        this.serviceConfiguration = serviceConfiguration;
    }

    @Override
    public void setVariableValue(VariableInstance variableInstance, Object value, String tenantId) {
        validateVariableName(variableInstance);
        value = transformJsonValue(value);
        if (variableInstance instanceof VariableInstanceEntity variableInstanceEntity) {
            VariableType variableType = determineVariableType(value);
            setVariableType(variableInstanceEntity, variableType);
        }
        variableInstance.setValue(value);
    }

    @Override
    public void updateVariableValue(VariableInstance variableInstance, Object value, String tenantId) {
        /* Always check if the type should be altered. It's possible that the previous type is lower in the type
         * checking chain (e.g. serializable) and will return true on isAbleToStore(), even though another type higher in the chain is eligible for storage.
         */
        value = transformJsonValue(value);
        if (variableInstance instanceof VariableInstanceEntity variableInstanceEntity) {
            VariableType variableType = determineVariableType(value);
            if (!variableType.equals(variableInstanceEntity.getType())) {
                updateVariableType(variableInstanceEntity, variableType);
            }
        }
        variableInstance.setValue(value);
    }

    /**
     * Validates that a persistent variable has a name that fits in the database column.
     * Transient variables are not stored and are not validated.
     *
     * @throws FlowableIllegalArgumentException if the name is null or longer than {@link #MAX_VARIABLE_NAME_LENGTH}
     */
    protected void validateVariableName(VariableInstance variableInstance) {
        if (variableInstance instanceof VariableInstanceEntity) {
            String name = variableInstance.getName();
            if (name == null) {
                throw new FlowableIllegalArgumentException("Variable name is null");
            }
            if (name.length() > MAX_VARIABLE_NAME_LENGTH) {
                throw new FlowableIllegalArgumentException("Variable name '" + name.substring(0, MAX_VARIABLE_NAME_LENGTH)
                        + "...' is longer than the maximum of " + MAX_VARIABLE_NAME_LENGTH + " characters");
            }
        }
    }

    protected Object transformJsonValue(Object value) {
        if (JsonUtil.isJsonNode(value)) {
            // If the value is JSON, we need to transform it to the json type that the variable json mapper understands.
            return serviceConfiguration.getVariableJsonMapper().transformToJsonNode(value);
        }
        return value;
    }

    protected void updateVariableType(VariableInstanceEntity variableInstance, VariableType variableType) {
        // variable type has changed
        variableInstance.setValue(null);
        setVariableType(variableInstance, variableType);
        variableInstance.forceUpdate();
    }

    protected VariableType determineVariableType(Object value) {
        return serviceConfiguration.getVariableTypes().findVariableType(value);
    }

    /**
     * Sets the type of the variable instance.
     * @param variableInstance the variable instance to be modified
     * @param type the type to be set for the variable instance
     */
    protected void setVariableType(VariableInstanceEntity variableInstance, VariableType type) {
        variableInstance.setTypeName(type.getTypeName());
        variableInstance.setType(type);
    }

}

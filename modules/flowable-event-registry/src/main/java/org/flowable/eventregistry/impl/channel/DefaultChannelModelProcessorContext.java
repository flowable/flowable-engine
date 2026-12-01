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
package org.flowable.eventregistry.impl.channel;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.eventregistry.api.ChannelDefinition;
import org.flowable.eventregistry.api.ChannelModelProcessorContext;
import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.api.EventRepositoryService;
import org.flowable.eventregistry.impl.EventRegistryEngineConfiguration;

/**
 * Default {@link ChannelModelProcessorContext} backed by the {@link EventRegistryEngineConfiguration}.
 *
 * @author Filip Hrisafov
 */
public class DefaultChannelModelProcessorContext implements ChannelModelProcessorContext {

    protected final ChannelDefinition channelDefinition;
    protected final EventRegistryEngineConfiguration engineConfiguration;
    protected final VariableContainer variableContainer;

    public DefaultChannelModelProcessorContext(ChannelDefinition channelDefinition, EventRegistryEngineConfiguration engineConfiguration) {
        this.channelDefinition = channelDefinition;
        this.engineConfiguration = engineConfiguration;
        this.variableContainer = new DefinitionVariableContainer(channelDefinition.getId(), channelDefinition.getKey(),
                channelDefinition.getDeploymentId(), ScopeTypes.CHANNEL, channelDefinition.getTenantId());
    }

    @Override
    public ChannelDefinition getChannelDefinition() {
        return channelDefinition;
    }

    @Override
    public String getTenantId() {
        return channelDefinition.getTenantId();
    }

    @Override
    public EventRegistry getEventRegistry() {
        return engineConfiguration.getEventRegistry();
    }

    @Override
    public EventRepositoryService getEventRepositoryService() {
        return engineConfiguration.getEventRepositoryService();
    }

    @Override
    public boolean isFallbackToDefaultTenant() {
        return engineConfiguration.isFallbackToDefaultTenant();
    }

    @Override
    public VariableContainer getVariableContainer() {
        return variableContainer;
    }

    @Override
    public Object resolve(String text) {
        try {
            return engineConfiguration.getChannelModelExpressionResolver().resolve(text, variableContainer);
        } catch (RuntimeException e) {
            StringBuilder message = new StringBuilder("Could not resolve [").append(text).append("] of channel [")
                    .append(channelDefinition.getKey()).append("] (");
            if (channelDefinition.getTenantId() != null && !channelDefinition.getTenantId().isEmpty()) {
                message.append("tenant [").append(channelDefinition.getTenantId()).append("], ");
            }
            message.append("deployment [").append(channelDefinition.getDeploymentId()).append("])");
            if (text != null && text.contains("${")) {
                message.append(". ${...} is evaluated as an expression, not as a Spring property placeholder;"
                        + " use #{environment.getRequiredProperty('...')} or enable channel SpEL (channelSpelEnabled)");
            }
            throw new FlowableIllegalArgumentException(message.toString(), e);
        }
    }

}

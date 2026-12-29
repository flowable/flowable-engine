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
package org.flowable.eventregistry.impl.pipeline;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.HasExpressionManagerEngineConfiguration;
import org.flowable.eventregistry.api.ChannelModelProcessor;
import org.flowable.eventregistry.api.ChannelModelProcessorContext;
import org.flowable.eventregistry.api.InboundEventChannelAdapter;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.DelegateExpressionInboundChannelModel;

import tools.jackson.databind.ObjectMapper;

/**
 * @author Filip Hrisafov
 */
public class DelegateExpressionInboundChannelModelProcessor implements ChannelModelProcessor {

    protected HasExpressionManagerEngineConfiguration engineConfiguration;
    protected ObjectMapper objectMapper;

    public DelegateExpressionInboundChannelModelProcessor(HasExpressionManagerEngineConfiguration engineConfiguration, ObjectMapper objectMapper) {
        this.engineConfiguration = engineConfiguration;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean canProcess(ChannelModel channelModel) {
        return channelModel instanceof DelegateExpressionInboundChannelModel;
    }

    @Override
    public boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel) {
        return channelModel instanceof DelegateExpressionInboundChannelModel;
    }

    @Override
    public void registerChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        if (channelModel instanceof DelegateExpressionInboundChannelModel) {
            registerChannelModel((DelegateExpressionInboundChannelModel) channelModel, context);
        }
    }

    protected void registerChannelModel(DelegateExpressionInboundChannelModel channelModel, ChannelModelProcessorContext context) {
        String delegateExpression = channelModel.getAdapterDelegateExpression();
        if (StringUtils.isNotEmpty(delegateExpression)) {
            Object channelAdapter = engineConfiguration.getExpressionManager()
                .createExpression(delegateExpression)
                .getValue(new TenantAwareChannelVariableContainer(context.getChannelDefinition()));
            if (!(channelAdapter instanceof InboundEventChannelAdapter)) {
                throw new FlowableIllegalArgumentException(
                    "Expected the delegate expression " + delegateExpression + " of the inbound channel model with key " + channelModel.getKey()
                        + " to resolve to " + InboundEventChannelAdapter.class + ", but resolved to " + (channelAdapter != null ? channelAdapter.getClass() : null));
            }
            channelModel.setInboundEventChannelAdapter(channelAdapter);
            ((InboundEventChannelAdapter) channelAdapter).setEventRegistry(context.getEventRegistry());
            ((InboundEventChannelAdapter) channelAdapter).setInboundChannelModel(channelModel);
        }
    }

    @Override
    public void unregisterChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        // Nothing to do
    }

    public HasExpressionManagerEngineConfiguration getEngineConfiguration() {
        return engineConfiguration;
    }

    public void setEngineConfiguration(HasExpressionManagerEngineConfiguration engineConfiguration) {
        this.engineConfiguration = engineConfiguration;
    }
}

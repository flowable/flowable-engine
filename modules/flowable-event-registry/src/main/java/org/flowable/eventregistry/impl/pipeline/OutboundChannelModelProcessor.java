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
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.eventregistry.api.ChannelModelProcessor;
import org.flowable.eventregistry.api.ChannelModelProcessorContext;
import org.flowable.eventregistry.api.OutboundEventProcessingPipeline;
import org.flowable.eventregistry.api.OutboundEventSerializer;
import org.flowable.eventregistry.impl.serialization.EventPayloadToJsonStringSerializer;
import org.flowable.eventregistry.impl.serialization.EventPayloadToXmlStringSerializer;
import org.flowable.eventregistry.impl.util.CommandContextUtil;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.OutboundChannelModel;

import tools.jackson.databind.ObjectMapper;

/**
 * @author Filip Hrisafov
 */
public class OutboundChannelModelProcessor implements ChannelModelProcessor {
    
    protected ObjectMapper objectMapper;
    
    public OutboundChannelModelProcessor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean canProcess(ChannelModel channelModel) {
        return channelModel instanceof OutboundChannelModel;
    }
    
    @Override
    public boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel) {
        return channelModel instanceof OutboundChannelModel;
    }

    @Override
    public void registerChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        if (channelModel instanceof OutboundChannelModel) {
            registerChannelModel((OutboundChannelModel) channelModel, context);
        }
    }

    protected void registerChannelModel(OutboundChannelModel outboundChannelModel, ChannelModelProcessorContext context) {
        if (outboundChannelModel.getOutboundEventProcessingPipeline() == null) {

            OutboundEventProcessingPipeline eventProcessingPipeline;

            if (StringUtils.isNotEmpty(outboundChannelModel.getPipelineDelegateExpression())) {
                eventProcessingPipeline = resolveExpression(outboundChannelModel.getPipelineDelegateExpression(), OutboundEventProcessingPipeline.class, context);
                
            } else if ("json".equals(outboundChannelModel.getSerializerType())) {
                OutboundEventSerializer eventSerializer = new EventPayloadToJsonStringSerializer(objectMapper);
                eventProcessingPipeline = new DefaultOutboundEventProcessingPipeline(eventSerializer);
                
            } else if ("xml".equals(outboundChannelModel.getSerializerType())) {
                OutboundEventSerializer eventSerializer = new EventPayloadToXmlStringSerializer();
                eventProcessingPipeline = new DefaultOutboundEventProcessingPipeline(eventSerializer);
                
            } else if ("expression".equals(outboundChannelModel.getSerializerType())) {
                if (StringUtils.isNotEmpty(outboundChannelModel.getSerializerDelegateExpression())) {
                    OutboundEventSerializer outboundEventSerializer = resolveExpression(
                            outboundChannelModel.getSerializerDelegateExpression(), OutboundEventSerializer.class, context);
                    eventProcessingPipeline = new DefaultOutboundEventProcessingPipeline(outboundEventSerializer);
                } else {
                    throw new FlowableException(
                        "The channel key " + outboundChannelModel.getKey()
                            + " is using expression deserialization, but pipelineDelegateExpression was not set.");
                }
            }  else {
                eventProcessingPipeline = null;
            }

            if (eventProcessingPipeline != null) {
                outboundChannelModel.setOutboundEventProcessingPipeline(eventProcessingPipeline);
            }

        }
    }

    protected <T> T resolveExpression(String expression, Class<T> type, ChannelModelProcessorContext context) {
        Object value = CommandContextUtil.getEventRegistryConfiguration().getExpressionManager()
            .createExpression(expression)
            .getValue(context.getVariableContainer());

        if (type.isInstance(value)) {
            return type.cast(value);
        }

        throw new FlowableIllegalArgumentException("Expected expression " + expression + " to resolve to " + type
                + ", but resolved to " + (value != null ? value.getClass() : null));
    }

    @Override
    public void unregisterChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        // nothing to do
    }
}

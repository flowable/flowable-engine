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
package org.flowable.eventregistry.api;

import org.flowable.eventregistry.model.ChannelModel;

/**
 * @author Filip Hrisafov
 */
public interface ChannelModelProcessor {

    boolean canProcess(ChannelModel channelModel);
    
    boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel);

    /**
     * @deprecated use {@link #registerChannelModel(ChannelModel, ChannelModelProcessorContext)} instead.
     * It throws an {@link UnsupportedOperationException} unless it is overridden.
     */
    @Deprecated
    default void registerChannelModel(ChannelModel channelModel, String tenantId, EventRegistry eventRegistry,
            EventRepositoryService eventRepositoryService,
            boolean fallbackToDefaultTenant) {
        throw new UnsupportedOperationException(getClass().getName()
                + " does not implement the deprecated registerChannelModel(ChannelModel, String, EventRegistry, EventRepositoryService, boolean);"
                + " call registerChannelModel(ChannelModel, ChannelModelProcessorContext) instead");
    }

    /**
     * @deprecated use {@link #unregisterChannelModel(ChannelModel, ChannelModelProcessorContext)} instead.
     * It does nothing unless it is overridden.
     */
    @Deprecated
    default void unregisterChannelModel(ChannelModel channelModel, String tenantId, EventRepositoryService eventRepositoryService) {
        // Nothing to unregister by default
    }

    /**
     * Registers the channel model. The engine calls this method every time a channel model is registered, e.g. on deployment,
     * on engine startup or cache reload, on change detection and when a rollback registers the previous channel model again.
     * It can be called repeatedly for the same channel. The default implementation delegates to the deprecated
     * {@link #registerChannelModel(ChannelModel, String, EventRegistry, EventRepositoryService, boolean)} for existing implementations.
     *
     * @param channelModel the channel model to register
     * @param context the context of the channel that is being processed
     */
    default void registerChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        registerChannelModel(channelModel, context.getTenantId(), context.getEventRegistry(),
                context.getEventRepositoryService(), context.isFallbackToDefaultTenant());
    }

    /**
     * Unregisters the channel model. The engine calls this method when a channel model is undeployed
     * and before every registration of a channel model, so it must handle channel models that were never registered.
     * The default implementation delegates to the deprecated
     * {@link #unregisterChannelModel(ChannelModel, String, EventRepositoryService)} for existing implementations.
     *
     * @param channelModel the channel model to unregister
     * @param context the context of the channel that is being processed
     */
    default void unregisterChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        unregisterChannelModel(channelModel, context.getTenantId(), context.getEventRepositoryService());
    }

}

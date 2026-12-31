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

import org.flowable.common.engine.api.variable.VariableContainer;

/**
 * The context in which a {@link ChannelModelProcessor} registers or unregisters a channel model.
 *
 * @author Filip Hrisafov
 */
public interface ChannelModelProcessorContext {

    /**
     * The definition of the channel that is being processed.
     */
    ChannelDefinition getChannelDefinition();

    /**
     * The tenant id of the channel that is being processed.
     */
    String getTenantId();

    /**
     * The event registry the channel model is registered with.
     */
    EventRegistry getEventRegistry();

    /**
     * The event repository service of the engine that deploys the channel model.
     */
    EventRepositoryService getEventRepositoryService();

    /**
     * Whether the default tenant is used as a fallback when no tenant specific definition is found.
     */
    boolean isFallbackToDefaultTenant();

    /**
     * The container for the channel definition (definition id, key, deployment id, tenant and scope type {@code channel}).
     * It holds no variables by itself and is the container {@link #resolve(String)} evaluates against.
     * The delegate expressions of the channel adapters use a separate tenant aware container that exposes {@code tenantId}.
     */
    VariableContainer getVariableContainer();

    /**
     * Resolves the expressions in the given text using the {@link #getVariableContainer()}.
     * The context is only valid while the channel model is being registered or unregistered
     * (which can happen on deployment, startup, change detection and rollback), so the values should be resolved eagerly.
     *
     * @param text the text to resolve
     * @return the typed value when the text is a single expression, a {@link String} when the text mixes literal text and expressions
     */
    Object resolve(String text);

}

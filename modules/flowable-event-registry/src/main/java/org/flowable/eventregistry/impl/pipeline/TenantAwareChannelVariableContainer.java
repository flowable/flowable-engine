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

import java.util.Set;

import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.eventregistry.api.ChannelDefinition;

/**
 * The {@link DefinitionVariableContainer} of a channel definition, which exposes the tenant of the channel as the {@code tenantId} variable.
 * Delegate expressions for channel adapters use it to select an adapter for the tenant of the channel.
 *
 * @author Filip Hrisafov
 */
public class TenantAwareChannelVariableContainer extends DefinitionVariableContainer {

    protected static final String TENANT_ID_VARIABLE = "tenantId";

    public TenantAwareChannelVariableContainer(ChannelDefinition channelDefinition) {
        super(channelDefinition.getId(), channelDefinition.getKey(), channelDefinition.getDeploymentId(), ScopeTypes.CHANNEL,
                channelDefinition.getTenantId());
    }

    @Override
    public boolean hasVariable(String variableName) {
        return TENANT_ID_VARIABLE.equals(variableName);
    }

    @Override
    public Set<String> getVariableNames() {
        return Set.of(TENANT_ID_VARIABLE);
    }

    @Override
    public Object getVariable(String variableName) {
        if (TENANT_ID_VARIABLE.equals(variableName)) {
            return getTenantId();
        }
        return null;
    }
}

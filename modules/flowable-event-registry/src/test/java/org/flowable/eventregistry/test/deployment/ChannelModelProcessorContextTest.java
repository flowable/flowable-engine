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
package org.flowable.eventregistry.test.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.DefaultExpressionManager;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.common.engine.impl.javax.el.ELContext;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.common.engine.impl.javax.el.ELResolver;
import org.flowable.eventregistry.api.ChannelDefinition;
import org.flowable.eventregistry.api.ChannelModelProcessor;
import org.flowable.eventregistry.api.ChannelModelProcessorContext;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.api.EventRepositoryService;
import org.flowable.eventregistry.api.InboundEventDeserializer;
import org.flowable.eventregistry.impl.pipeline.InboundChannelModelProcessor;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.test.AbstractFlowableEventTest;
import org.junit.jupiter.api.Test;

/**
 * @author Filip Hrisafov
 */
public class ChannelModelProcessorContextTest extends AbstractFlowableEventTest {

    protected static final String CHANNEL_RESOURCE = "org/flowable/eventregistry/test/deployment/simpleChannel.channel";

    @Test
    public void processorImplementingOnlyOldMethodsIsStillCalled() {
        OldMethodsChannelModelProcessor processor = new OldMethodsChannelModelProcessor();
        runWithProcessor(processor, () -> {
            deployChannel();
            deployChannel();

            assertThat(processor.registeredTenantIds).hasSize(2).containsOnly("");
            assertThat(processor.unregisteredTenantIds).hasSize(2).containsOnly("");
        });
    }

    @Test
    public void contextExposesChannelDefinitionAndVariableContainer() {
        ContextChannelModelProcessor processor = new ContextChannelModelProcessor(-1);
        runWithProcessor(processor, () -> {
            EventDeployment deployment = deployChannel();

            ChannelDefinition deployedDefinition = repositoryService.createChannelDefinitionQuery().channelDefinitionKey("myChannel").singleResult();
            assertThat(processor.registerContexts).hasSize(1);
            ChannelModelProcessorContext context = processor.registerContexts.get(0);
            assertThat(context.getChannelDefinition().getKey()).isEqualTo("myChannel");
            assertThat(context.getChannelDefinition().getId()).isEqualTo(deployedDefinition.getId());
            assertThat(context.getVariableContainer()).isInstanceOfSatisfying(DefinitionVariableContainer.class, variableContainer -> {
                assertThat(variableContainer.getScopeType()).isEqualTo("channel");
                assertThat(variableContainer.getDefinitionId()).isEqualTo(deployedDefinition.getId());
                assertThat(variableContainer.getDeploymentId()).isEqualTo(deployment.getId());
            });
            assertThat(context.resolve("${1 + 2}")).isEqualTo(3L);
            assertThat(context.resolve(null)).isNull();
            assertThat(context.resolve("")).isEqualTo("");
            assertThat(context.resolve("  ")).isEqualTo("  ");
        });
    }

    @Test
    public void processorImplementingOnlyTheContextRegisterMethodCanDeployMultipleVersions() {
        ContextChannelModelProcessor processor = new ContextChannelModelProcessor(-1);
        runWithProcessor(processor, () -> {
            deployChannel();
            deployChannel();

            assertThat(processor.registerContexts).hasSize(2);
            assertThat(repositoryService.createChannelDefinitionQuery().channelDefinitionKey("myChannel").list())
                    .extracting(ChannelDefinition::getVersion)
                    .containsExactlyInAnyOrder(1, 2);
        });
    }

    @Test
    public void contextExposesTenantOfTenantDeployment() {
        ContextChannelModelProcessor processor = new ContextChannelModelProcessor(-1);
        boolean originalFallback = eventEngineConfiguration.isFallbackToDefaultTenant();
        eventEngineConfiguration.setFallbackToDefaultTenant(true);
        try {
            runWithProcessor(processor, () -> {
                repositoryService.createDeployment().addClasspathResource(CHANNEL_RESOURCE).tenantId("tenantA").deploy();

                assertThat(processor.registerContexts).hasSize(1);
                ChannelModelProcessorContext context = processor.registerContexts.get(0);
                assertThat(context.getTenantId()).isEqualTo("tenantA");
                assertThat(context.getChannelDefinition().getTenantId()).isEqualTo("tenantA");
                assertThat(context.getVariableContainer().getTenantId()).isEqualTo("tenantA");
                assertThat(context.isFallbackToDefaultTenant()).isTrue();
            });
        } finally {
            eventEngineConfiguration.setFallbackToDefaultTenant(originalFallback);
        }
    }

    @Test
    public void resolveFailureNamesTheChannelAndHintsAtPlaceholders() {
        ResolvingChannelModelProcessor processor = new ResolvingChannelModelProcessor("${unknownBean.value}");
        runWithProcessor(processor, () -> {
            assertThatThrownBy(this::deployChannel)
                    .isInstanceOf(FlowableIllegalArgumentException.class)
                    .hasMessageContaining("myChannel")
                    .hasMessageContaining("${unknownBean.value}")
                    .hasMessageContaining("not as a Spring property placeholder")
                    .hasMessageNotContaining("tenant [")
                    .hasRootCauseInstanceOf(ELException.class);
        });
    }

    @Test
    public void resolveFailureWithoutPlaceholderHasNoHint() {
        ResolvingChannelModelProcessor processor = new ResolvingChannelModelProcessor("#{unknownBean.value}");
        runWithProcessor(processor, () -> {
            assertThatThrownBy(this::deployChannel)
                    .isInstanceOf(FlowableIllegalArgumentException.class)
                    .hasMessageContaining("myChannel")
                    .hasMessageContaining("#{unknownBean.value}")
                    .hasMessageNotContaining("Spring property placeholder")
                    .hasRootCauseInstanceOf(ELException.class);
        });
    }

    @Test
    public void rollbackReRegistersPreviousDefinitionWithItsOwnContext() {
        ContextChannelModelProcessor processor = new ContextChannelModelProcessor(2);
        runWithProcessor(processor, () -> {
            deployChannel();
            String firstDefinitionId = repositoryService.createChannelDefinitionQuery().channelDefinitionKey("myChannel").singleResult().getId();

            assertThatThrownBy(this::deployChannel).isInstanceOf(FlowableException.class);

            assertThat(processor.registerContexts.get(processor.registerContexts.size() - 1).getChannelDefinition().getId())
                    .isEqualTo(firstDefinitionId);
        });
    }

    @Test
    public void delegateExpressionsAreEvaluatedAgainstTheChannelVariableContainer() {
        ChannelScopedDeserializerELResolver elResolver = new ChannelScopedDeserializerELResolver();
        DefaultExpressionManager expressionManager = (DefaultExpressionManager) eventEngineConfiguration.getExpressionManager();
        expressionManager.addPreBeanResolver(elResolver);
        // The composite resolver is cached, setting the bean resolver again resets it
        expressionManager.setBeanResolver(expressionManager.getBeanResolver());
        try {
            repositoryService.createDeployment()
                    .addClasspathResource("org/flowable/eventregistry/test/deployment/channelScopedDeserializer.channel")
                    .deploy();

            assertThat(elResolver.variableContainer).isInstanceOfSatisfying(DefinitionVariableContainer.class, variableContainer -> {
                assertThat(variableContainer.getScopeType()).isEqualTo("channel");
                assertThat(variableContainer.getDefinitionKey()).isEqualTo("scopedChannel");
            });
        } finally {
            // The expression manager has no way to remove a resolver, so it is made inert for the other tests
            elResolver.active = false;
            repositoryService.createDeploymentQuery().list().forEach(deployment -> repositoryService.deleteDeployment(deployment.getId()));
            eventEngineConfiguration.getInboundChannelModelCacheManager().cleanChannelModels();
        }
    }

    protected EventDeployment deployChannel() {
        return repositoryService.createDeployment().addClasspathResource(CHANNEL_RESOURCE).deploy();
    }

    protected void runWithProcessor(ChannelModelProcessor processor, Runnable runnable) {
        List<ChannelModelProcessor> processors = (List<ChannelModelProcessor>) eventEngineConfiguration.getChannelModelProcessors();
        Map<Integer, ChannelModelProcessor> originalProcessors = new HashMap<>();
        for (int i = 0; i < processors.size(); i++) {
            if (processors.get(i) instanceof InboundChannelModelProcessor) {
                originalProcessors.put(i, processors.get(i));
                processors.set(i, processor);
            }
        }

        eventEngineConfiguration.getInboundChannelModelCacheManager().cleanChannelModels();

        try {
            runnable.run();
        } finally {
            originalProcessors.forEach(processors::set);

            eventEngineConfiguration.getInboundChannelModelCacheManager().cleanChannelModels();
            repositoryService.createDeploymentQuery().list().forEach(deployment -> repositoryService.deleteDeployment(deployment.getId()));
            // A failed deployment leaves its definition in the cache
            eventEngineConfiguration.getChannelDefinitionCache().clear();
        }
    }

    protected static class OldMethodsChannelModelProcessor implements ChannelModelProcessor {

        protected final List<String> registeredTenantIds = new ArrayList<>();
        protected final List<String> unregisteredTenantIds = new ArrayList<>();

        @Override
        public boolean canProcess(ChannelModel channelModel) {
            return true;
        }

        @Override
        public boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel) {
            return true;
        }

        @Override
        public void registerChannelModel(ChannelModel channelModel, String tenantId, EventRegistry eventRegistry,
                EventRepositoryService eventRepositoryService, boolean fallbackToDefaultTenant) {
            registeredTenantIds.add(tenantId);
        }

        @Override
        public void unregisterChannelModel(ChannelModel channelModel, String tenantId, EventRepositoryService eventRepositoryService) {
            unregisteredTenantIds.add(tenantId);
        }
    }

    protected static class ContextChannelModelProcessor implements ChannelModelProcessor {

        protected final int failOnRegisterNumber;
        protected final List<ChannelModelProcessorContext> registerContexts = new ArrayList<>();

        protected ContextChannelModelProcessor(int failOnRegisterNumber) {
            this.failOnRegisterNumber = failOnRegisterNumber;
        }

        @Override
        public boolean canProcess(ChannelModel channelModel) {
            return true;
        }

        @Override
        public boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel) {
            return true;
        }

        @Override
        public void registerChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
            registerContexts.add(context);
            // The registration with the failOnRegisterNumber (1 based) fails, the other registrations, like the re-registration of the previous definition, succeed
            if (registerContexts.size() == failOnRegisterNumber) {
                throw new FlowableException("Registration failed");
            }
        }
    }

    protected static class ResolvingChannelModelProcessor implements ChannelModelProcessor {

        protected final String text;

        protected ResolvingChannelModelProcessor(String text) {
            this.text = text;
        }

        @Override
        public boolean canProcess(ChannelModel channelModel) {
            return true;
        }

        @Override
        public boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel) {
            return true;
        }

        @Override
        public void registerChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
            context.resolve(text);
        }
    }

    protected static class ChannelScopedDeserializerELResolver extends ELResolver {

        protected boolean active = true;
        protected VariableContainer variableContainer;

        @Override
        public Object getValue(ELContext context, Object base, Object property) {
            if (active && base == null && "channelScopedDeserializer".equals(property)) {
                variableContainer = (VariableContainer) context.getContext(VariableContainer.class);
                context.setPropertyResolved(true);
                return (InboundEventDeserializer<Object>) rawEvent -> rawEvent;
            }
            return null;
        }

        @Override
        public Class<?> getType(ELContext context, Object base, Object property) {
            return null;
        }

        @Override
        public void setValue(ELContext context, Object base, Object property, Object value) {
            // read only
        }

        @Override
        public boolean isReadOnly(ELContext context, Object base, Object property) {
            return true;
        }

        @Override
        public Class<?> getCommonPropertyType(ELContext context, Object base) {
            return Object.class;
        }
    }
}

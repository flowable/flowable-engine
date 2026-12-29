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
package org.flowable.eventregistry.spring.rabbit;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.eventregistry.api.ChannelModelProcessor;
import org.flowable.eventregistry.api.ChannelModelProcessorContext;
import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.InboundChannelModel;
import org.flowable.eventregistry.model.RabbitInboundChannelModel;
import org.flowable.eventregistry.model.RabbitOutboundChannelModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.MessageListener;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListenerAnnotationBeanPostProcessor;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerEndpoint;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.amqp.core.MessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpoint;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.core.task.TaskExecutor;
import org.springframework.util.Assert;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

import tools.jackson.databind.ObjectMapper;

/**
 * @author Filip Hrisafov
 */
public class RabbitChannelDefinitionProcessor implements BeanFactoryAware, ApplicationContextAware, ApplicationListener<ContextRefreshedEvent>, ChannelModelProcessor {

    public static final String CHANNEL_ID_PREFIX = "org.flowable.eventregistry.rabbit.ChannelRabbitListenerEndpointContainer#";

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    protected RabbitListenerEndpointRegistry endpointRegistry;

    protected String containerFactoryBeanName = RabbitListenerAnnotationBeanPostProcessor.DEFAULT_RABBIT_LISTENER_CONTAINER_FACTORY_BEAN_NAME;

    protected RabbitOperations rabbitOperations;

    protected RabbitListenerContainerFactory<?> containerFactory;

    protected BeanFactory beanFactory;
    protected ApplicationContext applicationContext;
    protected boolean contextRefreshed;
    protected ObjectMapper objectMapper;

    public RabbitChannelDefinitionProcessor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }
    
    @Override
    public boolean canProcess(ChannelModel channelModel) {
        return channelModel instanceof RabbitInboundChannelModel || channelModel instanceof RabbitOutboundChannelModel;
    }
    
    @Override
    public boolean canProcessIfChannelModelAlreadyRegistered(ChannelModel channelModel) {
        return channelModel instanceof RabbitOutboundChannelModel;
    }

    @Override
    public void registerChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        String tenantId = context.getTenantId();

        if (channelModel instanceof RabbitInboundChannelModel) {
            RabbitInboundChannelModel rabbitChannelDefinition = (RabbitInboundChannelModel) channelModel;
            logger.info("Starting to register inbound channel {} in tenant {}", channelModel.getKey(), tenantId);

            RabbitListenerEndpoint endpoint = createRabbitListenerEndpoint(rabbitChannelDefinition, context);
            registerEndpoint(endpoint, null);
            logger.info("Finished registering inbound channel {} in tenant {}", channelModel.getKey(), tenantId);
        } else if (channelModel instanceof RabbitOutboundChannelModel) {
            logger.info("Starting to register outbound channel {} in tenant {}", channelModel.getKey(), tenantId);
            processOutboundDefinition((RabbitOutboundChannelModel) channelModel, context);
            logger.info("Finished registering outbound channel {} in tenant {}", channelModel.getKey(), tenantId);
        }
    }

    protected RabbitListenerEndpoint createRabbitListenerEndpoint(RabbitInboundChannelModel channelModel, ChannelModelProcessorContext context) {
        String endpointId = getEndpointId(channelModel, context.getTenantId());

        SimpleRabbitListenerEndpoint endpoint = new SimpleRabbitListenerEndpoint();

        endpoint.setId(endpointId);
        endpoint.setQueueNames(resolveQueues(channelModel, context));

        endpoint.setConcurrency(resolveExpressionAsStringOrInteger(channelModel.getConcurrency(), "concurrency", context));
        endpoint.setBeanFactory(beanFactory);

        endpoint.setExclusive(channelModel.isExclusive());

        endpoint.setPriority(resolvePriority(channelModel, context));
        endpoint.setAdmin(resolveAdmin(channelModel, context));
        endpoint.setTaskExecutor(resolveExecutor(channelModel, context));
        endpoint.setAckMode(resolveAckMode(channelModel, context));

        endpoint.setMessageListener(createMessageListener(context.getEventRegistry(), channelModel));
        return endpoint;
    }

    protected void processOutboundDefinition(RabbitOutboundChannelModel channelDefinition, ChannelModelProcessorContext context) {
        String routingKey = channelDefinition.getRoutingKey();
        if (channelDefinition.getOutboundEventChannelAdapter() == null && StringUtils.hasText(routingKey)) {
            String resolvedRoutingKey = resolveRequired(routingKey, "routingKey", context).toString();
            String exchange = resolveAsString(channelDefinition.getExchange(), context);
            channelDefinition
                .setOutboundEventChannelAdapter(new RabbitOperationsOutboundEventChannelAdapter(rabbitOperations, exchange, resolvedRoutingKey));
        }
    }

    protected String resolveExpressionAsStringOrInteger(String value, String attribute, ChannelModelProcessorContext context) {
        if (!StringUtils.hasLength(value)) {
            return null;
        }
        Object resolved = context.resolve(value);
        if (resolved == null) {
            return null;
        } else if (resolved instanceof String) {
            return (String) resolved;
        } else if (resolved instanceof Number) {
            return resolved.toString();
        } else {
            throw new FlowableIllegalArgumentException("The [" + attribute + "] must resolve to a String or a Number. "
                + "Resolved to [" + resolved.getClass() + "] for [" + value + "]");
        }
    }

    protected String[] resolveQueues(RabbitInboundChannelModel channelDefinition, ChannelModelProcessorContext context) {
        Collection<String> queues = channelDefinition.getQueues();
        if (queues == null) {
            throw new FlowableIllegalArgumentException("The [queues] of channel [" + channelDefinition.getKey() + "] must not be null");
        }

        List<String> resultQueues = new ArrayList<>();

        for (String queue : queues) {
            resolveQueues(resolveRequired(queue, "queues", context), resultQueues, channelDefinition);
        }

        return resultQueues.toArray(new String[0]);
    }

    protected void resolveQueues(Object resolvedValue, List<String> result, RabbitInboundChannelModel channelDefinition) {
        Object resolvedValueToUse = resolvedValue;
        if (resolvedValueToUse instanceof String[]) {
            resolvedValueToUse = Arrays.asList((String[]) resolvedValueToUse);
        }

        if (resolvedValueToUse instanceof String) {
            result.add((String) resolvedValueToUse);
        } else if (resolvedValueToUse instanceof Queue) {
            result.add(((Queue) resolvedValueToUse).getName());
        } else if (resolvedValueToUse instanceof Iterable) {
            for (Object object : (Iterable<?>) resolvedValueToUse) {
                resolveQueues(object, result, channelDefinition);
            }
        } else {
            throw new FlowableIllegalArgumentException("The [queues] of channel [" + channelDefinition.getKey()
                    + "] must resolve to a String[], a String or a Queue, but resolved to [" + (resolvedValue != null ? resolvedValue.getClass() : null) + "]");
        }
    }

    protected Integer resolvePriority(RabbitInboundChannelModel channelDefinition, ChannelModelProcessorContext context) {
        String priority = resolveAsString(channelDefinition.getPriority(), context);
        if (StringUtils.hasText(priority)) {
            try {
                return Integer.valueOf(priority);
            } catch (NumberFormatException ex) {
                throw new FlowableIllegalArgumentException("The [priority] of channel [" + channelDefinition.getKey() + "] must be an integer", ex);
            }
        } else {
            return null;
        }
    }

    protected RabbitAdmin resolveAdmin(RabbitInboundChannelModel channelDefinition, ChannelModelProcessorContext context) {
        Object resolvedAdmin = resolveIfPresent(channelDefinition.getAdmin(), context);
        if (resolvedAdmin instanceof RabbitAdmin) {
            return (RabbitAdmin) resolvedAdmin;
        }
        if (resolvedAdmin != null && !(resolvedAdmin instanceof String)) {
            throw new FlowableIllegalArgumentException("The [admin] of channel [" + context.getChannelDefinition().getKey()
                    + "] must resolve to a " + RabbitAdmin.class.getSimpleName() + " or a bean name, but resolved to [" + resolvedAdmin.getClass() + "]");
        }
        String rabbitAdmin = (String) resolvedAdmin;
        if (StringUtils.hasText(rabbitAdmin)) {
            Assert.state(this.beanFactory != null, "BeanFactory must be set to resolve RabbitAdmin by bean name");
            try {
                return this.beanFactory.getBean(rabbitAdmin, RabbitAdmin.class);
            } catch (NoSuchBeanDefinitionException ex) {
                throw new FlowableIllegalArgumentException("The [admin] of channel [" + channelDefinition.getKey() + "] is not the name of a RabbitAdmin bean", ex);
            }
        } else {
            return null;
        }
    }

    protected AcknowledgeMode resolveAckMode(RabbitInboundChannelModel channelDefinition, ChannelModelProcessorContext context) {
        String ackModeAttr = channelDefinition.getAckMode();
        if (StringUtils.hasText(ackModeAttr)) {
            Object ackMode = context.resolve(ackModeAttr);
            if (ackMode instanceof String) {
                try {
                    return AcknowledgeMode.valueOf((String) ackMode);
                } catch (IllegalArgumentException ex) {
                    throw new FlowableIllegalArgumentException("The [ackMode] of channel [" + channelDefinition.getKey() + "] is not a valid AcknowledgeMode", ex);
                }
            } else if (ackMode instanceof AcknowledgeMode) {
                return (AcknowledgeMode) ackMode;
            } else {
                throw new FlowableIllegalArgumentException("The [ackMode] of channel [" + channelDefinition.getKey()
                        + "] must resolve to a String or an AcknowledgeMode, but resolved to [" + (ackMode != null ? ackMode.getClass() : null) + "]");
            }
        } else {
            return null;
        }
    }

    protected TaskExecutor resolveExecutor(RabbitInboundChannelModel channelDefinition, ChannelModelProcessorContext context) {
        Object resolvedExecutor = resolveIfPresent(channelDefinition.getExecutor(), context);
        if (resolvedExecutor instanceof TaskExecutor) {
            return (TaskExecutor) resolvedExecutor;
        }
        if (resolvedExecutor != null && !(resolvedExecutor instanceof String)) {
            throw new FlowableIllegalArgumentException("The [executor] of channel [" + context.getChannelDefinition().getKey()
                    + "] must resolve to a " + TaskExecutor.class.getSimpleName() + " or a bean name, but resolved to [" + resolvedExecutor.getClass() + "]");
        }
        String executorBeanName = (String) resolvedExecutor;
        if (StringUtils.hasText(executorBeanName)) {
            Assert.state(this.beanFactory != null, "BeanFactory must be set to resolve TaskExecutor by bean name");
            try {
                return this.beanFactory.getBean(executorBeanName, TaskExecutor.class);
            } catch (NoSuchBeanDefinitionException ex) {
                throw new FlowableIllegalArgumentException("The [executor] of channel [" + channelDefinition.getKey() + "] is not the name of a TaskExecutor bean", ex);
            }
        } else {
            return null;
        }
    }

    protected Object resolveIfPresent(String value, ChannelModelProcessorContext context) {
        return value != null ? context.resolve(value) : null;
    }

    protected Object resolveRequired(String value, String attribute, ChannelModelProcessorContext context) {
        Object resolved = resolveIfPresent(value, context);
        if (value != null && resolved == null) {
            throw new FlowableIllegalArgumentException("The [" + attribute + "] of channel [" + context.getChannelDefinition().getKey()
                    + "] resolved to null for [" + value + "]");
        }
        return resolved;
    }

    protected String resolveAsString(String value, ChannelModelProcessorContext context) {
        Object resolved = resolveIfPresent(value, context);
        return resolved != null ? resolved.toString() : null;
    }

    protected MessageListener createMessageListener(EventRegistry eventRegistry, InboundChannelModel inboundChannelModel) {
        return new RabbitChannelMessageListenerAdapter(eventRegistry, inboundChannelModel);
    }

    @Override
    public void unregisterChannelModel(ChannelModel channelModel, ChannelModelProcessorContext context) {
        String tenantId = context.getTenantId();
        logger.info("Starting to unregister channel {} in tenant {}", channelModel.getKey(), tenantId);
        String endpointId = getEndpointId(channelModel, tenantId);
        // currently it is not possible to unregister a listener container
        // In order not to do a lot of the logic that Spring does we are manually accessing the containers to remove them
        // see https://github.com/spring-projects/spring-framework/issues/24228
        MessageListenerContainer listenerContainer = endpointRegistry.getListenerContainer(endpointId);
        if (listenerContainer != null) {
            logger.debug("Stopping message listener {} for channel {} in tenant {}", listenerContainer, channelModel.getKey(), tenantId);
            listenerContainer.stop();
        }

        if (listenerContainer instanceof DisposableBean) {
            try {
                logger.debug("Destroying message listener {} for channel {} in tenant {}", listenerContainer, channelModel.getKey(), tenantId);
                ((DisposableBean) listenerContainer).destroy();
            } catch (Exception e) {
                throw new RuntimeException("Failed to destroy listener container", e);
            }
        }

        Field listenerContainersField = ReflectionUtils.findField(endpointRegistry.getClass(), "listenerContainers");
        if (listenerContainersField != null) {
            listenerContainersField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, MessageListenerContainer> listenerContainers = (Map<String, MessageListenerContainer>) ReflectionUtils
                .getField(listenerContainersField, endpointRegistry);
            if (listenerContainers != null) {
                listenerContainers.remove(endpointId);
            }
        } else {
            throw new IllegalStateException("Endpoint registry " + endpointRegistry + " does not have listenerContainers field");
        }

        logger.info("Finished unregistering channel {} in tenant {}", channelModel.getKey(), tenantId);
    }

    /**
     * Register a new {@link RabbitListenerEndpoint} alongside the
     * {@link RabbitListenerContainerFactory} to use to create the underlying container.
     * <p>The {@code factory} may be {@code null} if the default factory has to be
     * used for that endpoint.
     */
    protected void registerEndpoint(RabbitListenerEndpoint endpoint, RabbitListenerContainerFactory<?> factory) {
        Assert.notNull(endpoint, "Endpoint must not be null");
        Assert.hasText(endpoint.getId(), "Endpoint id must be set");

        Assert.state(this.endpointRegistry != null, "No RabbitListenerEndpointRegistry set");
        // We need to start the container immediately only if the endpoint registry is already running,
        // otherwise we should not start it and leave it to the registry to start all the containers when it starts.
        // If we do not do that then it is possible that @RabbitListener will not be started
        // We also need to start immediately if the application context has already been refreshed.
        // If we don't and the endpoint has no registered containers then our endpoint will never be started.
        // This also makes sure that we are not going to start our listener earlier than the RabbitListenerEndpointRegistry
        boolean startImmediately = contextRefreshed || endpointRegistry.isRunning();
        logger.info("Registering endpoint {} with start immediately {}", endpoint, startImmediately);
        endpointRegistry.registerListenerContainer(endpoint, resolveContainerFactory(endpoint, factory), startImmediately);
        logger.info("Finished registering endpoint {}", endpoint);
    }

    protected RabbitListenerContainerFactory<?> resolveContainerFactory(RabbitListenerEndpoint endpoint, RabbitListenerContainerFactory<?> containerFactory) {
        if (containerFactory != null) {
            return containerFactory;
        } else if (this.containerFactory != null) {
            return this.containerFactory;
        } else if (containerFactoryBeanName != null) {
            Assert.state(beanFactory != null, "BeanFactory must be set to obtain container factory by bean name");
            // Consider changing this if live change of the factory is required...
            this.containerFactory = beanFactory.getBean(containerFactoryBeanName, RabbitListenerContainerFactory.class);
            return this.containerFactory;
        } else {
            throw new IllegalStateException("Could not resolve the " +
                RabbitListenerContainerFactory.class.getSimpleName() + " to use for [" +
                endpoint + "] no factory was given and no default is set.");
        }
    }

    protected String getEndpointId(ChannelModel channelModel, String tenantId) {
        String channelDefinitionKey = channelModel.getKey();
        if (!StringUtils.hasText(tenantId)) {
            return CHANNEL_ID_PREFIX + channelDefinitionKey;
        }
        return CHANNEL_ID_PREFIX + tenantId + "#" + channelDefinitionKey;
    }

    @Override
    public void setBeanFactory(BeanFactory beanFactory) throws BeansException {
        this.beanFactory = beanFactory;
    }

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }

    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        if (event.getApplicationContext() == this.applicationContext) {
            this.contextRefreshed = true;
        }
    }

    public RabbitOperations getRabbitOperations() {
        return rabbitOperations;
    }

    public void setRabbitOperations(RabbitOperations rabbitOperations) {
        this.rabbitOperations = rabbitOperations;
    }

    public RabbitListenerEndpointRegistry getEndpointRegistry() {
        return endpointRegistry;
    }

    public void setEndpointRegistry(RabbitListenerEndpointRegistry endpointRegistry) {
        this.endpointRegistry = endpointRegistry;
    }

    public String getContainerFactoryBeanName() {
        return containerFactoryBeanName;
    }

    public void setContainerFactoryBeanName(String containerFactoryBeanName) {
        this.containerFactoryBeanName = containerFactoryBeanName;
    }

    public RabbitListenerContainerFactory<?> getContainerFactory() {
        return containerFactory;
    }

    public void setContainerFactory(RabbitListenerContainerFactory<?> containerFactory) {
        this.containerFactory = containerFactory;
    }

}

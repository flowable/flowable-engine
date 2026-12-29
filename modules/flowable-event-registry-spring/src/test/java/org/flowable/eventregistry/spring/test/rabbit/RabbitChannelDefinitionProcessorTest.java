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
package org.flowable.eventregistry.spring.test.rabbit;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.api.EventRegistryEvent;
import org.flowable.eventregistry.api.EventRepositoryService;
import org.flowable.eventregistry.api.model.EventPayloadTypes;
import org.flowable.eventregistry.api.runtime.EventInstance;
import org.flowable.eventregistry.api.runtime.EventPayloadInstance;
import org.flowable.eventregistry.impl.runtime.EventInstanceImpl;
import org.flowable.eventregistry.impl.runtime.EventPayloadInstanceImpl;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.EventPayload;
import org.flowable.eventregistry.spring.rabbit.RabbitChannelDefinitionProcessor;
import org.flowable.eventregistry.spring.test.TestEventConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.util.ClearSystemProperty;
import org.springframework.amqp.core.AcknowledgeMode;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.beans.DirectFieldAccessor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.test.context.TestPropertySource;

/**
 * @author Filip Hrisafov
 */
@RabbitEventTest
@TestPropertySource(properties = {
        "application.test.rabbit-queue=test-expression-customer"
})
class RabbitChannelDefinitionProcessorTest {

    @Autowired
    protected RabbitTemplate rabbitTemplate;

    @Autowired
    protected EventRegistry eventRegistry;

    @Autowired
    protected EventRepositoryService eventRepositoryService;

    @Autowired
    protected RabbitAdmin rabbitAdmin;

    @Autowired
    protected RabbitListenerEndpointRegistry endpointRegistry;

    @Autowired
    protected SimpleAsyncTaskExecutor rabbitTestTaskExecutor;

    protected TestEventConsumer testEventConsumer;

    protected Collection<String> queuesToDelete = new HashSet<>();

    @BeforeEach
    void setUp() {
        testEventConsumer = new TestEventConsumer();
        eventRegistry.registerEventRegistryEventConsumer(testEventConsumer);
    }

    @AfterEach
    void tearDown() {
        testEventConsumer.clear();
        
        List<EventDeployment> deployments = eventRepositoryService.createDeploymentQuery().list();
        for (EventDeployment eventDeployment : deployments) {
            eventRepositoryService.deleteDeployment(eventDeployment.getId());
        }

        eventRegistry.removeFlowableEventRegistryEventConsumer(testEventConsumer);

        queuesToDelete.forEach(rabbitAdmin::deleteQueue);
    }

    @Test
    @ClearSystemProperty(key = "channelExpressionExecuted")
    void deployingChannelWithSpelOnlyExpressionFails() {
        assertThatThrownBy(() -> eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("#{T(java.lang.System).setProperty('channelExpressionExecuted', 'executed')}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy())
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessageContaining("testChannel")
            .hasMessageContaining("#{T(java.lang.System).setProperty('channelExpressionExecuted', 'executed')}")
            .hasRootCauseInstanceOf(ELException.class);

        assertThat(System.getProperty("channelExpressionExecuted")).isNull();
    }

    @Test
    void optionalExchangeResolvingToNullUsesTheDefaultExchange() {
        queuesToDelete.add("outbound-optional-exchange");
        rabbitAdmin.declareQueue(new Queue("outbound-optional-exchange", true));

        eventRepositoryService.createEventModelBuilder()
                .resourceName("testEvent.event")
                .key("customer")
                .correlationParameter("customer", EventPayloadTypes.STRING)
                .payload("name", EventPayloadTypes.STRING)
                .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
                .key("outboundOptionalExchange")
                .resourceName("outbound.channel")
                .rabbitChannelAdapter("outbound-optional-exchange")
                .exchange("${environment.getProperty('application.test.missing')}")
                .eventProcessingPipeline()
                .jsonSerializer()
                .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundOptionalExchange");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        eventRegistry.sendEventOutbound(new EventInstanceImpl("customer", payloadInstances), Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("outbound-optional-exchange", 10_000);
        assertThat(message).isNotNull();
        assertThatJson(message).isEqualTo("{ customer: 'kermit', name: 'Kermit the Frog' }");
    }

    @Test
    void deployingOutboundChannelWithMissingRequiredPropertyFails() {
        assertThatThrownBy(() -> eventRepositoryService.createOutboundChannelModelBuilder()
            .key("missingOutbound")
            .resourceName("missing.channel")
            .rabbitChannelAdapter("${environment.getRequiredProperty('application.test.missing')}")
            .eventProcessingPipeline()
            .jsonSerializer()
            .deploy())
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessageContaining("missingOutbound")
            .hasMessageContaining("${environment.getRequiredProperty('application.test.missing')}")
            .hasRootCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void deployingInboundChannelWithNullResolvedAttributeFails() {
        assertThatThrownBy(() -> eventRepositoryService.createInboundChannelModelBuilder()
            .key("missingInbound")
            .resourceName("missing.channel")
            .rabbitChannelAdapter("${environment.getProperty('application.test.missing')}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy())
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The [queues] of channel [missingInbound] resolved to null for [${environment.getProperty('application.test.missing')}]");
    }

    @Test
    void deployingInboundChannelWithMissingRequiredPropertyInMixedTextFails() {
        assertThatThrownBy(() -> eventRepositoryService.createInboundChannelModelBuilder()
            .key("missingMixed")
            .resourceName("missing.channel")
            .rabbitChannelAdapter("inbound-${environment.getRequiredProperty('application.test.missing')}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy())
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessageContaining("missingMixed")
            .hasMessageContaining("inbound-${environment.getRequiredProperty('application.test.missing')}")
            .hasRootCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void concurrencyAdminAndExecutorAreResolvedFromExpressions() {
        queuesToDelete.add("test-resolved-settings");
        rabbitAdmin.declareQueue(new Queue("test-resolved-settings", true));

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("resolvedSettings")
            .resourceName("resolved.channel")
            .rabbitChannelAdapter("test-resolved-settings")
            .concurrency("${2}")
            .admin("${rabbitAdmin}")
            .executor("${rabbitTestTaskExecutor}")
            .priority("${1 + 1}")
            .ackMode("${'MANUAL'}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        SimpleMessageListenerContainer container = getListenerContainer("resolvedSettings");
        DirectFieldAccessor accessor = new DirectFieldAccessor(container);
        assertThat(accessor.getPropertyValue("concurrentConsumers")).isEqualTo(2);
        assertThat(accessor.getPropertyValue("amqpAdmin")).isSameAs(rabbitAdmin);
        assertThat(accessor.getPropertyValue("taskExecutor")).isSameAs(rabbitTestTaskExecutor);
        assertThat(accessor.getPropertyValue("consumerArgs")).isEqualTo(Map.of("x-priority", 2));
        assertThat(container.getAcknowledgeMode()).isEqualTo(AcknowledgeMode.MANUAL);
    }

    @Test
    void adminAndExecutorAreResolvedFromBeanNames() {
        queuesToDelete.add("test-resolved-bean-names");
        rabbitAdmin.declareQueue(new Queue("test-resolved-bean-names", true));

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("resolvedBeanNames")
            .resourceName("resolved.channel")
            .rabbitChannelAdapter("test-resolved-bean-names")
            .concurrency("3")
            .admin("rabbitAdmin")
            .executor("rabbitTestTaskExecutor")
            .ackMode("AUTO")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        SimpleMessageListenerContainer container = getListenerContainer("resolvedBeanNames");
        DirectFieldAccessor accessor = new DirectFieldAccessor(container);
        assertThat(accessor.getPropertyValue("concurrentConsumers")).isEqualTo(3);
        assertThat(accessor.getPropertyValue("amqpAdmin")).isSameAs(rabbitAdmin);
        assertThat(accessor.getPropertyValue("taskExecutor")).isSameAs(rabbitTestTaskExecutor);
        assertThat(container.getAcknowledgeMode()).isEqualTo(AcknowledgeMode.AUTO);
    }

    @Test
    void adminResolvingToUnsupportedTypeFails() {
        assertThatThrownBy(() -> eventRepositoryService.createInboundChannelModelBuilder()
            .key("invalidAdmin")
            .resourceName("invalid.channel")
            .rabbitChannelAdapter("test-invalid-admin")
            .admin("${1 + 1}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy())
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The [admin] of channel [invalidAdmin] must resolve to a RabbitAdmin or a bean name, but resolved to [class java.lang.Long]");
    }

    @Test
    void executorResolvingToUnsupportedTypeFails() {
        assertThatThrownBy(() -> eventRepositoryService.createInboundChannelModelBuilder()
            .key("invalidExecutor")
            .resourceName("invalid.channel")
            .rabbitChannelAdapter("test-invalid-executor")
            .executor("${1 + 1}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy())
            .isInstanceOf(FlowableIllegalArgumentException.class)
            .hasMessage("The [executor] of channel [invalidExecutor] must resolve to a TaskExecutor or a bean name, but resolved to [class java.lang.Long]");
    }

    protected SimpleMessageListenerContainer getListenerContainer(String channelKey) {
        return (SimpleMessageListenerContainer) endpointRegistry.getListenerContainer(RabbitChannelDefinitionProcessor.CHANNEL_ID_PREFIX + channelKey);
    }

    @Test
    void routingKeyWithWildcardsIsKeptLiteral() {
        TopicExchange exchange = new TopicExchange("test-expression-customer");
        rabbitAdmin.declareExchange(exchange);
        Queue queue = new Queue("outbound-customer", true);
        rabbitAdmin.declareQueue(queue);
        queuesToDelete.add("outbound-customer");
        Binding binding = BindingBuilder.bind(queue).to(exchange).with("orders.#");
        rabbitAdmin.declareBinding(binding);

        try {
            eventRepositoryService.createEventModelBuilder()
                    .resourceName("testEvent.event")
                    .key("customer")
                    .correlationParameter("customer", EventPayloadTypes.STRING)
                    .payload("name", EventPayloadTypes.STRING)
                    .deploy();

            eventRepositoryService.createOutboundChannelModelBuilder()
                    .key("outboundCustomer")
                    .resourceName("outbound.channel")
                    .rabbitChannelAdapter("orders.#")
                    .exchange("test-expression-customer")
                    .eventProcessingPipeline()
                    .jsonSerializer()
                    .deploy();

            ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

            Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
            payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
            payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
            EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

            eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

            Object message = rabbitTemplate.receiveAndConvert("outbound-customer", 10_000);
            assertThat(message).isNotNull();
            assertThatJson(message)
                    .isEqualTo("{"
                            + "  customer: 'kermit',"
                            + "  name: 'Kermit the Frog'"
                            + "}");
        } finally {
            rabbitAdmin.removeBinding(binding);
            rabbitAdmin.deleteExchange(exchange.getName());
        }
    }

    @Test
    void eventShouldBeReceivedWhenChannelDefinitionIsRegistered() {
        rabbitAdmin.declareQueue(new Queue("test-customer"));
        queuesToDelete.add("test-customer");

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("test-customer")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        rabbitTemplate.convertAndSend("test-customer", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"kermit\","
            + "    \"name\": \"Kermit the Frog\""
            + "}");

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance eventInstance = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(eventInstance).isNotNull();
        assertThat(eventInstance.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit"),
                tuple("name", "Kermit the Frog")
            );
        assertThat(eventInstance.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit")
            );
    }

    @Test
    void rabbitQueueIsCorrectlyResolvedFromExpression() {
        rabbitAdmin.declareQueue(new Queue("test-expression-customer"));
        queuesToDelete.add("test-expression-customer");

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("${environment.getRequiredProperty('application.test.rabbit-queue')}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        rabbitTemplate.convertAndSend("test-expression-customer", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"kermit\","
            + "    \"name\": \"Kermit the Frog\""
            + "}");

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance eventInstance = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(eventInstance).isNotNull();
        assertThat(eventInstance.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit"),
                tuple("name", "Kermit the Frog")
            );
        assertThat(eventInstance.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit")
            );
    }

    @Test
    void rabbitQueueIsCorrectlyResolvedFromExpressionUsingEnvironmentAsBean() {
        rabbitAdmin.declareQueue(new Queue("test-expression-customer-environment"));
        queuesToDelete.add("test-expression-customer-environment");

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("${environment.getRequiredProperty('application.test.rabbit-queue')}-environment")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        rabbitTemplate.convertAndSend("test-expression-customer-environment", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"kermit\","
            + "    \"name\": \"Kermit the Frog\""
            + "}");

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance eventInstance = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(eventInstance).isNotNull();
        assertThat(eventInstance.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit"),
                tuple("name", "Kermit the Frog")
            );
        assertThat(eventInstance.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit")
            );
    }

    @Test
    void rabbitQueueIsCorrectlyResolvedFromExpressionUsingCustomBean() {
        rabbitAdmin.declareQueue(new Queue("inbound-custom-bean-customer"));
        queuesToDelete.add("inbound-custom-bean-customer");

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("inbound-${customPropertiesBean.getProperty('custom-bean-customer')}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        rabbitTemplate.convertAndSend("inbound-custom-bean-customer", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"kermit\","
            + "    \"name\": \"Kermit the Frog\""
            + "}");

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance eventInstance = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(eventInstance).isNotNull();
        assertThat(eventInstance.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit"),
                tuple("name", "Kermit the Frog")
            );
        assertThat(eventInstance.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit")
            );
    }

    @Test
    void rabbitQueueIsCorrectlyResolvedFromExpressionUsingCombinationForProperty() {
        rabbitAdmin.declareQueue(new Queue("combination-test-expression-customer"));
        queuesToDelete.add("combination-test-expression-customer");

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("combination-${environment.getRequiredProperty('application.test.rabbit-queue')}")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        rabbitTemplate.convertAndSend("combination-test-expression-customer", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"kermit\","
            + "    \"name\": \"Kermit the Frog\""
            + "}");

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance eventInstance = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(eventInstance).isNotNull();
        assertThat(eventInstance.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit"),
                tuple("name", "Kermit the Frog")
            );
        assertThat(eventInstance.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit")
            );
    }

    @Test
    void eventShouldBeReceivedAfterChannelDefinitionIsRegistered() {
        rabbitAdmin.declareQueue(new Queue("test-customer"));
        queuesToDelete.add("test-customer");

        rabbitTemplate.convertAndSend("test-customer", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"kermit\","
            + "    \"name\": \"Kermit the Frog\""
            + "}");
        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("test-customer")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        rabbitTemplate.convertAndSend("test-customer", "{"
            + "    \"eventKey\": \"test\","
            + "    \"customer\": \"fozzie\","
            + "    \"name\": \"Fozzie Bear\""
            + "}");

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test", "test"));

        EventInstance kermitEvent = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(kermitEvent).isNotNull();
        assertThat(kermitEvent.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit"),
                tuple("name", "Kermit the Frog")
            );
        assertThat(kermitEvent.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "kermit")
            );

        EventInstance fozzieEvent = (EventInstance) testEventConsumer.getEvents().get(1).getEventObject();

        assertThat(fozzieEvent).isNotNull();
        assertThat(fozzieEvent.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "fozzie"),
                tuple("name", "Fozzie Bear")
            );
        assertThat(fozzieEvent.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("customer", "fozzie")
            );
    }
    
    @Test
    void eventWithSimpleHeader() {
        rabbitAdmin.declareQueue(new Queue("test-customer"));
        queuesToDelete.add("test-customer");
        
        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .payload("name", EventPayloadTypes.STRING)
            .header("testStringHeader", EventPayloadTypes.STRING)
            .deploy();

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("test-customer")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();

        rabbitTemplate.convertAndSend("test-customer", "{"
                + "    \"eventKey\": \"test\","
                + "    \"name\": \"Kermit the Frog\""
                + "}", messageProcessor -> {
                
            messageProcessor.getMessageProperties().getHeaders().put("testStringHeader", "123");
            return messageProcessor;
        });

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance kermitEvent = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(kermitEvent).isNotNull();
        assertThat(kermitEvent.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("name", "Kermit the Frog"),
                tuple("testStringHeader", "123")
            );
        assertThat(kermitEvent.getCorrelationParameterInstances()).isEmpty();
    }
    
    @Test
    void eventWithMultipleHeaders() {
        rabbitAdmin.declareQueue(new Queue("test-customer"));
        queuesToDelete.add("test-customer");
        
        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("test")
            .payload("name", EventPayloadTypes.STRING)
            .header("testStringHeader", EventPayloadTypes.STRING)
            .header("testLongHeader", EventPayloadTypes.LONG)
            .header("testIntHeader", EventPayloadTypes.INTEGER)
            .header("testBooleanHeader", EventPayloadTypes.BOOLEAN)
            .header("testDoubleHeader", EventPayloadTypes.DOUBLE)
            .header("testCustomerHeader", "custom")
            .deploy();

        eventRepositoryService.createInboundChannelModelBuilder()
            .key("testChannel")
            .resourceName("test.channel")
            .rabbitChannelAdapter("test-customer")
            .eventProcessingPipeline()
            .jsonDeserializer()
            .detectEventKeyUsingJsonField("eventKey")
            .jsonFieldsMapDirectlyToPayload()
            .deploy();
        
        Map<String, String> customerObj = new HashMap<>();
        customerObj.put("name", "John Doe");

        rabbitTemplate.convertAndSend("test-customer", "{"
                + "    \"eventKey\": \"test\","
                + "    \"name\": \"Kermit the Frog\""
                + "}", messageProcessor -> {
                
            Map<String, Object> headerMap = messageProcessor.getMessageProperties().getHeaders();
            headerMap.put("testStringHeader", "123");
            headerMap.put("testLongHeader", 123l);
            headerMap.put("testIntHeader", 123);
            headerMap.put("testBooleanHeader", true);
            headerMap.put("testDoubleHeader", 12.3d);
            headerMap.put("testCustomerHeader", customerObj);
            return messageProcessor;
        });

        await("receive events")
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                .extracting(EventRegistryEvent::getType)
                .containsExactlyInAnyOrder("test"));

        EventInstance kermitEvent = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

        assertThat(kermitEvent).isNotNull();
        assertThat(kermitEvent.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
            .containsExactlyInAnyOrder(
                tuple("name", "Kermit the Frog"),
                tuple("testStringHeader", "123"),
                tuple("testLongHeader", 123l),
                tuple("testIntHeader", 123),
                tuple("testBooleanHeader", true),
                tuple("testDoubleHeader", 12.3),
                tuple("testCustomerHeader", customerObj)
            );
        assertThat(kermitEvent.getCorrelationParameterInstances()).isEmpty();
    }

    @Test
    void eventShouldBeSendAfterOutboundChannelDefinitionIsRegisteredWithDefinedExchange() {
        TopicExchange exchange = new TopicExchange("flowable-test");
        rabbitAdmin.declareExchange(exchange);
        Queue queue = new Queue("outbound-customer", true);
        rabbitAdmin.declareQueue(queue);
        Binding binding = BindingBuilder.bind(queue).to(exchange).with("customer");
        rabbitAdmin.declareBinding(binding);

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("customer")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
            .key("outboundCustomer")
            .resourceName("outbound.channel")
            .rabbitChannelAdapter("customer")
            .exchange("flowable-test")
            .eventProcessingPipeline()
            .jsonSerializer()
            .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

        eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("outbound-customer");
        assertThat(message).isNotNull();
        assertThatJson(message)
            .isEqualTo("{"
                + "  customer: 'kermit',"
                + "  name: 'Kermit the Frog'"
                + "}");

        rabbitAdmin.removeBinding(binding);
        rabbitAdmin.deleteExchange(exchange.getName());
    }

    @Test
    void eventShouldBeSendAfterOutboundChannelDefinitionIsRegisteredWithUndefinedExchange() {
        rabbitAdmin.declareQueue(new Queue("outbound-customer"));
        queuesToDelete.add("outbound-customer");

        eventRepositoryService.createEventModelBuilder()
            .resourceName("testEvent.event")
            .key("customer")
            .correlationParameter("customer", EventPayloadTypes.STRING)
            .payload("name", EventPayloadTypes.STRING)
            .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
            .key("outboundCustomer")
            .resourceName("outboundCustomer.channel")
            .rabbitChannelAdapter("outbound-customer")
            .eventProcessingPipeline()
            .jsonSerializer()
            .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

        eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("outbound-customer");
        assertThat(message).isNotNull();
        assertThatJson(message)
            .isEqualTo("{"
                + "  customer: 'kermit',"
                + "  name: 'Kermit the Frog'"
                + "}");
    }

    @Test
    void eventShouldBeReceivedWhenChannelModelIsDeployed() {
        rabbitAdmin.declareQueue(new Queue("test-customer"));
        queuesToDelete.add("test-customer");

        EventDeployment deployment = eventRepositoryService.createDeployment()
            .addClasspathResource("org/flowable/eventregistry/spring/test/deployment/rabbitEvent.event")
            .addClasspathResource("org/flowable/eventregistry/spring/test/deployment/rabbitChannel.channel")
            .deploy();

        try {
            rabbitTemplate.convertAndSend("test-customer", "{"
                + "    \"eventKey\": \"test\","
                + "    \"customer\": \"kermit\","
                + "    \"name\": \"Kermit the Frog\""
                + "}");

            await("receive events")
                .atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> assertThat(testEventConsumer.getEvents())
                    .extracting(EventRegistryEvent::getType)
                    .containsExactlyInAnyOrder("test"));

            EventInstance eventInstance = (EventInstance) testEventConsumer.getEvents().get(0).getEventObject();

            assertThat(eventInstance).isNotNull();
            assertThat(eventInstance.getPayloadInstances())
                .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
                .containsExactlyInAnyOrder(
                    tuple("customer", "kermit"),
                    tuple("name", "Kermit the Frog")
                );
            assertThat(eventInstance.getCorrelationParameterInstances())
                .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getValue)
                .containsExactlyInAnyOrder(
                    tuple("customer", "kermit")
                );

        } finally {
            eventRepositoryService.deleteDeployment(deployment.getId());
        }
    }

    @Test
    void eventShouldBeSendAfterOutboundChannelModelIsDeployed() {
        rabbitAdmin.declareQueue(new Queue("outbound-customer"));
        queuesToDelete.add("outbound-customer");

        EventDeployment deployment = eventRepositoryService.createDeployment()
            .addClasspathResource("org/flowable/eventregistry/spring/test/deployment/rabbitOutboundEvent.event")
            .addClasspathResource("org/flowable/eventregistry/spring/test/deployment/rabbitOutboundChannel.channel")
            .deploy();

        try {

            ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

            Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
            payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
            payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
            EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

            eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

            Object message = rabbitTemplate.receiveAndConvert("outbound-customer");
            assertThat(message).isNotNull();
            assertThatJson(message)
                .isEqualTo("{"
                    + "  customer: 'kermit',"
                    + "  name: 'Kermit the Frog'"
                    + "}");
        } finally {
            eventRepositoryService.deleteDeployment(deployment.getId());
        }
    }

    @Test
    void rabbitOutboundChannelShouldResolveRoutingKeyFromExpression() {
        rabbitAdmin.declareQueue(new Queue("test-expression-customer"));
        queuesToDelete.add("test-expression-customer");

        eventRepositoryService.createEventModelBuilder()
                .resourceName("testEvent.event")
                .key("customer")
                .correlationParameter("customer", EventPayloadTypes.STRING)
                .payload("name", EventPayloadTypes.STRING)
                .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
                .key("outboundCustomer")
                .resourceName("outboundCustomer.channel")
                .rabbitChannelAdapter("${environment.getRequiredProperty('application.test.rabbit-queue')}")
                .eventProcessingPipeline()
                .jsonSerializer()
                .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

        eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("test-expression-customer", 10_000);
        assertThat(message).isNotNull();
        assertThatJson(message)
                .isEqualTo("{"
                        + "  customer: 'kermit',"
                        + "  name: 'Kermit the Frog'"
                        + "}");
    }

    @Test
    void rabbitOutboundChannelShouldResolveRoutingKeyFromExpressionUsingCombinationForProperty() {
        rabbitAdmin.declareQueue(new Queue("combination-test-expression-customer"));
        queuesToDelete.add("combination-test-expression-customer");

        eventRepositoryService.createEventModelBuilder()
                .resourceName("testEvent.event")
                .key("customer")
                .correlationParameter("customer", EventPayloadTypes.STRING)
                .payload("name", EventPayloadTypes.STRING)
                .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
                .key("outboundCustomer")
                .resourceName("outboundCustomer.channel")
                .rabbitChannelAdapter("combination-${environment.getRequiredProperty('application.test.rabbit-queue')}")
                .eventProcessingPipeline()
                .jsonSerializer()
                .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

        eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("combination-test-expression-customer", 10_000);
        assertThat(message).isNotNull();
        assertThatJson(message)
                .isEqualTo("{"
                        + "  customer: 'kermit',"
                        + "  name: 'Kermit the Frog'"
                        + "}");
    }

    @Test
    void rabbitOutboundChannelShouldResolveRoutingKeyFromExpressionUsingEnvironmentAsBean() {
        rabbitAdmin.declareQueue(new Queue("test-expression-customer-environment"));
        queuesToDelete.add("test-expression-customer-environment");

        eventRepositoryService.createEventModelBuilder()
                .resourceName("testEvent.event")
                .key("customer")
                .correlationParameter("customer", EventPayloadTypes.STRING)
                .payload("name", EventPayloadTypes.STRING)
                .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
                .key("outboundCustomer")
                .resourceName("outboundCustomer.channel")
                .rabbitChannelAdapter("${environment.getRequiredProperty('application.test.rabbit-queue')}-environment")
                .eventProcessingPipeline()
                .jsonSerializer()
                .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

        eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("test-expression-customer-environment", 10_000);
        assertThat(message).isNotNull();
        assertThatJson(message)
                .isEqualTo("{"
                        + "  customer: 'kermit',"
                        + "  name: 'Kermit the Frog'"
                        + "}");
    }

    @Test
    void rabbitOutboundChannelShouldResolveRoutingKeyFromExpressionUsingCustomBean() {
        rabbitAdmin.declareQueue(new Queue("outbound-custom-bean-customer"));
        queuesToDelete.add("outbound-custom-bean-customer");

        eventRepositoryService.createEventModelBuilder()
                .resourceName("testEvent.event")
                .key("customer")
                .correlationParameter("customer", EventPayloadTypes.STRING)
                .payload("name", EventPayloadTypes.STRING)
                .deploy();

        eventRepositoryService.createOutboundChannelModelBuilder()
                .key("outboundCustomer")
                .resourceName("outboundCustomer.channel")
                .rabbitChannelAdapter("outbound-${customPropertiesBean.getProperty('custom-bean-customer')}")
                .eventProcessingPipeline()
                .jsonSerializer()
                .deploy();

        ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

        Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
        payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
        EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

        eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

        Object message = rabbitTemplate.receiveAndConvert("outbound-custom-bean-customer", 10_000);
        assertThat(message).isNotNull();
        assertThatJson(message)
                .isEqualTo("{"
                        + "  customer: 'kermit',"
                        + "  name: 'Kermit the Frog'"
                        + "}");
    }

    @Test
    void rabbitOutboundChannelShouldResolveExchangeFromExpression() {
        TopicExchange exchange = new TopicExchange("test-expression-customer");
        rabbitAdmin.declareExchange(exchange);
        Queue queue = new Queue("outbound-customer", true);
        rabbitAdmin.declareQueue(queue);
        queuesToDelete.add("outbound-customer");
        Binding binding = BindingBuilder.bind(queue).to(exchange).with("customer");
        rabbitAdmin.declareBinding(binding);

        try {
            eventRepositoryService.createEventModelBuilder()
                    .resourceName("testEvent.event")
                    .key("customer")
                    .correlationParameter("customer", EventPayloadTypes.STRING)
                    .payload("name", EventPayloadTypes.STRING)
                    .deploy();

            eventRepositoryService.createOutboundChannelModelBuilder()
                    .key("outboundCustomer")
                    .resourceName("outbound.channel")
                    .rabbitChannelAdapter("customer")
                    .exchange("${environment.getRequiredProperty('application.test.rabbit-queue')}")
                    .eventProcessingPipeline()
                    .jsonSerializer()
                    .deploy();

            ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("outboundCustomer");

            Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
            payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
            payloadInstances.add(new EventPayloadInstanceImpl(new EventPayload("name", EventPayloadTypes.STRING), "Kermit the Frog"));
            EventInstance kermitEvent = new EventInstanceImpl("customer", payloadInstances);

            eventRegistry.sendEventOutbound(kermitEvent, Collections.singleton(channelModel));

            Object message = rabbitTemplate.receiveAndConvert("outbound-customer", 10_000);
            assertThat(message).isNotNull();
            assertThatJson(message)
                    .isEqualTo("{"
                            + "  customer: 'kermit',"
                            + "  name: 'Kermit the Frog'"
                            + "}");
        } finally {
            rabbitAdmin.removeBinding(binding);
            rabbitAdmin.deleteExchange(exchange.getName());
        }

    }

    @Test
    void invalidAdapterConfigurationIsAClientError() {
        assertInvalidChannel("\"queues\": [ \"${true}\" ]", "The [queues] of channel [invalidChannel] must resolve to a String[], a String or a Queue, but resolved to [class java.lang.Boolean]");
        assertInvalidChannel("\"destination\": \"none\"", "The [queues] of channel [invalidChannel] must not be null");
        assertInvalidChannel("\"queues\": [ \"test\" ], \"priority\": \"high\"", "The [priority] of channel [invalidChannel] must be an integer");
        assertInvalidChannel("\"queues\": [ \"test\" ], \"concurrency\": \"${true}\"", "The [concurrency] must resolve to a String or a Number. Resolved to [class java.lang.Boolean] for [${true}]");
        assertInvalidChannel("\"queues\": [ \"test\" ], \"admin\": \"missing\"", "The [admin] of channel [invalidChannel] is not the name of a RabbitAdmin bean");
        assertInvalidChannel("\"queues\": [ \"test\" ], \"executor\": \"missing\"", "The [executor] of channel [invalidChannel] is not the name of a TaskExecutor bean");
        assertInvalidChannel("\"queues\": [ \"test\" ], \"ackMode\": \"sometimes\"", "The [ackMode] of channel [invalidChannel] is not a valid AcknowledgeMode");
        assertInvalidChannel("\"queues\": [ \"test\" ], \"ackMode\": \"${true}\"", "The [ackMode] of channel [invalidChannel] must resolve to a String or an AcknowledgeMode, but resolved to [class java.lang.Boolean]");
    }

    protected void assertInvalidChannel(String configuration, String message) {
        assertThatThrownBy(() -> eventRepositoryService.createDeployment()
                .addChannelDefinition("invalid.channel", """
                        { "key": "invalidChannel", "channelType": "inbound", "type": "rabbit", "deserializerType": "json",
                          "channelEventKeyDetection": { "fixedValue": "customer" }, %s }
                        """.formatted(configuration))
                .deploy())
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(message);
    }
}

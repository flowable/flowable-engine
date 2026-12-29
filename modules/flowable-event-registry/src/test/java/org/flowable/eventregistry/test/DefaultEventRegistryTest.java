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
package org.flowable.eventregistry.test;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.assertj.core.api.ThrowableAssert;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.eventregistry.api.EventConsumerInfo;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.api.EventRegistryEvent;
import org.flowable.eventregistry.api.EventRegistryEventConsumer;
import org.flowable.eventregistry.api.EventRegistryNonMatchingEventConsumer;
import org.flowable.eventregistry.api.EventRegistryProcessingInfo;
import org.flowable.eventregistry.api.EventRepositoryService;
import org.flowable.eventregistry.api.InboundEventChannelAdapter;
import org.flowable.eventregistry.api.InboundEventDeserializer;
import org.flowable.eventregistry.api.InboundEventKeyDetector;
import org.flowable.eventregistry.api.InboundEventPayloadExtractor;
import org.flowable.eventregistry.api.OutboundEventProcessingPipeline;
import org.flowable.eventregistry.api.model.EventPayloadTypes;
import org.flowable.eventregistry.api.runtime.EventInstance;
import org.flowable.eventregistry.api.runtime.EventPayloadInstance;
import org.flowable.eventregistry.impl.DefaultInboundEvent;
import org.flowable.eventregistry.impl.DefaultInboundEventProcessor;
import org.flowable.eventregistry.impl.event.FlowableEventRegistryEvent;
import org.flowable.eventregistry.impl.pipeline.DefaultInboundEventProcessingPipeline;
import org.flowable.eventregistry.impl.runtime.EventInstanceImpl;
import org.flowable.eventregistry.impl.runtime.EventPayloadInstanceImpl;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.EventModel;
import org.flowable.eventregistry.model.EventPayload;
import org.flowable.eventregistry.model.InboundChannelModel;
import org.flowable.eventregistry.model.OutboundChannelModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import net.javacrumbs.jsonunit.core.Option;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * @author Joram Barrez
 * @author Filip Hrisafov
 */
public class DefaultEventRegistryTest extends AbstractFlowableEventTest {

    protected TestEventConsumer testEventConsumer;

    protected Map<Object, Object> initialBeans;

    @BeforeEach
    public void setup() {
        testEventConsumer = new TestEventConsumer();
        initialBeans = eventEngineConfiguration.getExpressionManager().getBeans();
        eventEngineConfiguration.getExpressionManager().setBeans(new HashMap<>());

        EventRegistry eventRegistry = eventEngineConfiguration.getEventRegistry();
        eventRegistry.registerEventRegistryEventConsumer(this.testEventConsumer);
        eventRegistry.setInboundEventProcessor(new DefaultInboundEventProcessor(eventRegistry));
    }

    @AfterEach
    public void tearDown() {
        eventEngineConfiguration.getExpressionManager().setBeans(initialBeans);
        List<EventDeployment> eventDeployments = repositoryService.createDeploymentQuery().list();
        for (EventDeployment eventDeployment : eventDeployments) {
            repositoryService.deleteDeployment(eventDeployment.getId());
        }
    }

    @Test
    public void testPropertiesPassedToChannelAdapter() {
        TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannel();
        assertThat(inboundEventChannelAdapter.inboundChannelModel.getKey()).isEqualTo("test-channel");
        assertThat(inboundEventChannelAdapter.eventRegistry).isEqualTo(eventEngineConfiguration.getEventRegistry());
    }

    @Test
    public void testDefaultInboundEventPipeline() {
        TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannel();

        repositoryService.createEventModelBuilder()
                .key("myEvent")
                .resourceName("myEvent.event")
                .correlationParameter("customerId", EventPayloadTypes.STRING)
                .payload("payload1", EventPayloadTypes.STRING)
                .payload("payload2", EventPayloadTypes.INTEGER)
                .deploy();

        inboundEventChannelAdapter.triggerTestEvent();

        assertThat(testEventConsumer.eventsReceived).hasSize(1);
        FlowableEventRegistryEvent eventRegistryEvent = (FlowableEventRegistryEvent) testEventConsumer.eventsReceived.get(0);

        EventInstance eventInstance = eventRegistryEvent.getEventInstance();
        assertThat(eventInstance.getEventKey()).isEqualTo("myEvent");

        assertThat(eventInstance.getCorrelationParameterInstances())
                .extracting(EventPayloadInstance::getValue)
                .containsOnly("test");
        assertThat(eventInstance.getPayloadInstances())
                .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getDefinitionType, EventPayloadInstance::getValue)
                .containsOnly(
                        tuple("customerId", EventPayloadTypes.STRING, "test"),
                        tuple("payload1", EventPayloadTypes.STRING, "Hello World"),
                        tuple("payload2", EventPayloadTypes.INTEGER, 123)
                );
    }
    
    @Test
    public void testFullPayloadPropertyName() {
        TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannel();

        repositoryService.createEventModelBuilder()
                .key("myEvent")
                .resourceName("myEvent.event")
                .fullPayload("fullPayload")
                .deploy();

        inboundEventChannelAdapter.triggerTestEvent();

        assertThat(testEventConsumer.eventsReceived).hasSize(1);
        FlowableEventRegistryEvent eventRegistryEvent = (FlowableEventRegistryEvent) testEventConsumer.eventsReceived.get(0);

        EventInstance eventInstance = eventRegistryEvent.getEventInstance();
        assertThat(eventInstance.getEventKey()).isEqualTo("myEvent");

        assertThat(eventInstance.getPayloadInstances()).hasSize(1);
        EventPayloadInstance payloadInstance = eventInstance.getPayloadInstances().iterator().next();
        assertThatJson(payloadInstance.getValue())
            .when(Option.IGNORING_EXTRA_FIELDS)
            .isEqualTo("{"
                    + "    type: 'myEvent',"
                    + "    customerId: 'test',"
                    + "    payload1: 'Hello World',"
                    + "    payload2: 123"
                    + "}");
    }
    
    @Test
    public void testFullPayloadPropertyNameWithCorrelationAndPayload() {
        TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannel();

        repositoryService.createEventModelBuilder()
                .key("myEvent")
                .resourceName("myEvent.event")
                .correlationParameter("customerId", EventPayloadTypes.STRING)
                .payload("payload1", EventPayloadTypes.STRING)
                .fullPayload("fullPayload")
                .deploy();

        inboundEventChannelAdapter.triggerTestEvent();

        assertThat(testEventConsumer.eventsReceived).hasSize(1);
        FlowableEventRegistryEvent eventRegistryEvent = (FlowableEventRegistryEvent) testEventConsumer.eventsReceived.get(0);

        EventInstance eventInstance = eventRegistryEvent.getEventInstance();
        assertThat(eventInstance.getEventKey()).isEqualTo("myEvent");

        assertThat(eventInstance.getCorrelationParameterInstances())
            .extracting(EventPayloadInstance::getValue)
            .containsOnly("test");
        assertThat(eventInstance.getPayloadInstances())
            .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getDefinitionType, EventPayloadInstance::getValue)
            .contains(
                    tuple("customerId", EventPayloadTypes.STRING, "test"),
                    tuple("payload1", EventPayloadTypes.STRING, "Hello World")
            );
        
        EventPayloadInstance payloadInstance = null;
        
        for (EventPayloadInstance eventPayloadInstance : eventInstance.getPayloadInstances()) {
            if ("fullPayload".equalsIgnoreCase(eventPayloadInstance.getDefinitionName())) {
                payloadInstance = eventPayloadInstance;
            }
        }
        
        assertThat(payloadInstance).isNotNull();
        assertThatJson(payloadInstance.getValue())
            .when(Option.IGNORING_EXTRA_FIELDS)
            .isEqualTo("{"
                    + "    type: 'myEvent',"
                    + "    customerId: 'test',"
                    + "    payload1: 'Hello World',"
                    + "    payload2: 123"
                    + "}");
    }

    @Test
    public void testDefaultInboundEventPipelineWithCustomDeserializerAndExtractor() {
        TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannelWithCustomDeserializer();

        repositoryService.createEventModelBuilder()
                .key("myEvent")
                .resourceName("myEvent.event")
                .correlationParameter("customerId", EventPayloadTypes.STRING)
                .payload("payload1", EventPayloadTypes.STRING)
                .payload("payload2", EventPayloadTypes.INTEGER)
                .deploy();

        inboundEventChannelAdapter.triggerTestEvent();

        assertThat(testEventConsumer.eventsReceived).hasSize(1);
        FlowableEventRegistryEvent eventRegistryEvent = (FlowableEventRegistryEvent) testEventConsumer.eventsReceived.get(0);

        EventInstance eventInstance = eventRegistryEvent.getEventInstance();
        assertThat(eventInstance.getEventKey()).isEqualTo("myEvent");

        assertThat(eventInstance.getCorrelationParameterInstances())
                .extracting(EventPayloadInstance::getValue)
                .containsOnly("test");
        assertThat(eventInstance.getPayloadInstances())
                .extracting(p -> p.getEventPayloadDefinition().getName(), p -> p.getEventPayloadDefinition().getType(), EventPayloadInstance::getValue)
                .containsOnly(
                        tuple("customerId", EventPayloadTypes.STRING, "test"),
                        tuple("payload1", EventPayloadTypes.STRING, "Hello World"),
                        tuple("payload2", EventPayloadTypes.INTEGER, 123)
                );
    }
    
    @Test
    public void testMissingEventConsumer() {
        eventEngineConfiguration.getEventRegistryEventConsumers().remove(testEventConsumer.getConsumerKey());
        TestNonMatchingEventConsumer testNonMatchingEventConsumer = new TestNonMatchingEventConsumer();
        eventEngineConfiguration.setNonMatchingEventConsumer(testNonMatchingEventConsumer);
        try {
            TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannel();
    
            repositoryService.createEventModelBuilder()
                    .key("myEvent")
                    .resourceName("myEvent.event")
                    .correlationParameter("customerId", EventPayloadTypes.STRING)
                    .payload("payload1", EventPayloadTypes.STRING)
                    .payload("payload2", EventPayloadTypes.INTEGER)
                    .deploy();
    
            inboundEventChannelAdapter.triggerTestEvent();
    
            assertThat(testNonMatchingEventConsumer.eventsReceived).hasSize(1);
            FlowableEventRegistryEvent eventRegistryEvent = (FlowableEventRegistryEvent) testNonMatchingEventConsumer.eventsReceived.get(0);
    
            EventInstance eventInstance = eventRegistryEvent.getEventInstance();
            assertThat(eventInstance.getEventKey()).isEqualTo("myEvent");
    
            assertThat(eventInstance.getCorrelationParameterInstances())
                    .extracting(EventPayloadInstance::getValue)
                    .containsOnly("test");
            assertThat(eventInstance.getPayloadInstances())
                    .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getDefinitionType, EventPayloadInstance::getValue)
                    .containsOnly(
                            tuple("customerId", EventPayloadTypes.STRING, "test"),
                            tuple("payload1", EventPayloadTypes.STRING, "Hello World"),
                            tuple("payload2", EventPayloadTypes.INTEGER, 123)
                    );
            
        } finally {
            eventEngineConfiguration.setNonMatchingEventConsumer(null);
        }
    }
    
    @Test
    public void testMissingEventConsumerNotCalled() {
        TestNonMatchingEventConsumer testNonMatchingEventConsumer = new TestNonMatchingEventConsumer();
        eventEngineConfiguration.setNonMatchingEventConsumer(testNonMatchingEventConsumer);
        try {
            TestInboundEventChannelAdapter inboundEventChannelAdapter = setupTestChannel();
    
            repositoryService.createEventModelBuilder()
                    .key("myEvent")
                    .resourceName("myEvent.event")
                    .correlationParameter("customerId", EventPayloadTypes.STRING)
                    .payload("payload1", EventPayloadTypes.STRING)
                    .payload("payload2", EventPayloadTypes.INTEGER)
                    .deploy();
    
            inboundEventChannelAdapter.triggerTestEvent();
    
            assertThat(testNonMatchingEventConsumer.eventsReceived).hasSize(0);
            assertThat(testEventConsumer.eventsReceived).hasSize(1);
            FlowableEventRegistryEvent eventRegistryEvent = (FlowableEventRegistryEvent) testEventConsumer.eventsReceived.get(0);
    
            EventInstance eventInstance = eventRegistryEvent.getEventInstance();
            assertThat(eventInstance.getEventKey()).isEqualTo("myEvent");
    
            assertThat(eventInstance.getCorrelationParameterInstances())
                    .extracting(EventPayloadInstance::getValue)
                    .containsOnly("test");
            assertThat(eventInstance.getPayloadInstances())
                    .extracting(EventPayloadInstance::getDefinitionName, EventPayloadInstance::getDefinitionType, EventPayloadInstance::getValue)
                    .containsOnly(
                            tuple("customerId", EventPayloadTypes.STRING, "test"),
                            tuple("payload1", EventPayloadTypes.STRING, "Hello World"),
                            tuple("payload2", EventPayloadTypes.INTEGER, 123)
                    );
            
        } finally {
            eventEngineConfiguration.setNonMatchingEventConsumer(null);
        }
    }

    protected TestInboundEventChannelAdapter setupTestChannel() {
        TestInboundEventChannelAdapter inboundEventChannelAdapter = new TestInboundEventChannelAdapter(eventEngineConfiguration.getObjectMapper());
        eventEngineConfiguration.getExpressionManager().getBeans()
                .put("inboundEventChannelAdapter", inboundEventChannelAdapter);

        eventEngineConfiguration.getEventRepositoryService().createInboundChannelModelBuilder()
                .key("test-channel")
                .resourceName("test.channel")
                .channelAdapter("${inboundEventChannelAdapter}")
                .jsonDeserializer()
                .detectEventKeyUsingJsonField("type")
                .jsonFieldsMapDirectlyToPayload()
                .deploy();

        return inboundEventChannelAdapter;
    }

    @SuppressWarnings("unchecked")
    protected TestInboundEventChannelAdapter setupTestChannelWithCustomDeserializer() {
        eventEngineConfiguration.getEventRepositoryService().createInboundChannelModelBuilder()
                .key("test-channel")
                .resourceName("test.channel")
                .jmsChannelAdapter("test")
                .eventProcessingPipeline()
                .jsonDeserializer()
                .fixedEventKey("test")
                .jsonFieldsMapDirectlyToPayload()
                .deploy();

        TestInboundEventChannelAdapter inboundEventChannelAdapter = new TestInboundEventChannelAdapter(eventEngineConfiguration.getObjectMapper());
        InboundChannelModel inboundChannelModel = (InboundChannelModel) eventEngineConfiguration.getEventRepositoryService()
                .getChannelModelByKey("test-channel");
        DefaultInboundEventProcessingPipeline<Customer> inboundEventProcessingPipeline = (DefaultInboundEventProcessingPipeline<Customer>) inboundChannelModel
                .getInboundEventProcessingPipeline();
        inboundEventProcessingPipeline.setInboundEventDeserializer(new InboundEventDeserializer<>() {

            @Override
            public Customer deserialize(Object rawEvent) {
                return eventEngineConfiguration.getObjectMapper().readValue(rawEvent.toString(), Customer.class);
            }

        });

        inboundEventProcessingPipeline.setInboundEventKeyDetector(new InboundEventKeyDetector<>() {

            @Override
            public String detectEventDefinitionKey(Customer payload) {
                return payload.getType();
            }
        });
        
        inboundEventProcessingPipeline.setInboundEventPayloadExtractor(new InboundEventPayloadExtractor<>() {

            @Override
            public Collection<EventPayloadInstance> extractPayload(EventModel eventModel, Customer customer, String parentDeploymentId, String tenantId) {
                Collection<EventPayloadInstance> payloadInstances = new ArrayList<>();
                for (EventPayload eventPayloadDefinition : eventModel.getPayload()) {
                    switch (eventPayloadDefinition.getName()) {
                        case "payload1":
                            payloadInstances.add(new EventPayloadInstanceImpl(eventPayloadDefinition, customer.getPayload1()));
                            break;
                        case "payload2":
                            payloadInstances.add(new EventPayloadInstanceImpl(eventPayloadDefinition, customer.getPayload2()));
                            break;
                        case "customerId":
                            payloadInstances.add(new EventPayloadInstanceImpl(eventPayloadDefinition, customer.getCustomerId()));
                            break;
                    }
                }

                return payloadInstances;
            }
        });

        inboundEventChannelAdapter.setInboundChannelModel(inboundChannelModel);
        inboundEventChannelAdapter.setEventRegistry(eventEngineConfiguration.getEventRegistry());

        return inboundEventChannelAdapter;
    }

    private static class TestEventConsumer implements EventRegistryEventConsumer {

        public List<EventRegistryEvent> eventsReceived = new ArrayList<>();

        @Override
        public String getConsumerKey() {
            return "myTestEventConsumer";
        }
        
        @Override
        public EventRegistryProcessingInfo eventReceived(EventRegistryEvent event) {
            eventsReceived.add(event);
            EventRegistryProcessingInfo eventRegistryProcessingInfo = new EventRegistryProcessingInfo();
            eventRegistryProcessingInfo.addEventConsumerInfo(new EventConsumerInfo());
            return eventRegistryProcessingInfo;
        }

    }

    private static class TestInboundEventChannelAdapter implements InboundEventChannelAdapter {

        public InboundChannelModel inboundChannelModel;
        public EventRegistry eventRegistry;
        protected final ObjectMapper objectMapper;

        private TestInboundEventChannelAdapter(ObjectMapper objectMapper) {
            this.objectMapper = objectMapper;
        }

        @Override
        public void setInboundChannelModel(InboundChannelModel inboundChannelModel) {
            this.inboundChannelModel = inboundChannelModel;
        }

        @Override
        public void setEventRegistry(EventRegistry eventRegistry) {
            this.eventRegistry = eventRegistry;
        }

        public void triggerTestEvent() {
            ObjectNode json = objectMapper.createObjectNode();
            json.put("type", "myEvent");
            json.put("customerId", "test");
            json.put("payload1", "Hello World");
            json.put("payload2", 123);
            eventRegistry.eventReceived(inboundChannelModel, objectMapper.writeValueAsString(json));
        }
    }
    
    private static class TestNonMatchingEventConsumer implements EventRegistryNonMatchingEventConsumer {

        public List<EventRegistryEvent> eventsReceived = new ArrayList<>();

        @Override
        public void handleNonMatchingEvent(EventRegistryEvent event, EventRegistryProcessingInfo eventRegistryProcessingInfo) {
            eventsReceived.add(event);
        }

    }

    private static class Customer {

        protected String type;
        protected String customerId;
        protected String payload1;
        protected Integer payload2;

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getCustomerId() {
            return customerId;
        }

        public void setCustomerId(String customerId) {
            this.customerId = customerId;
        }

        public String getPayload1() {
            return payload1;
        }

        public void setPayload1(String payload1) {
            this.payload1 = payload1;
        }

        public Integer getPayload2() {
            return payload2;
        }

        public void setPayload2(Integer payload2) {
            this.payload2 = payload2;
        }
    }

    @Test
    public void testReceiveInvalidJsonEvent() {
        setupTestChannel();
        InboundChannelModel channelModel = (InboundChannelModel) repositoryService.getChannelModelByKey("test-channel");

        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, "{ secretContent"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Could not deserialize event to json");
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, "{ \"type\": \"unknownEvent\" }"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("No event model found for event key unknownEvent");
    }

    @Test
    public void testReceiveInvalidXmlEvent() {
        eventEngineConfiguration.getExpressionManager().getBeans()
                .put("inboundEventChannelAdapter", new TestInboundEventChannelAdapter(eventEngineConfiguration.getObjectMapper()));
        eventEngineConfiguration.getEventRepositoryService().createInboundChannelModelBuilder()
                .key("xml-channel")
                .resourceName("xml.channel")
                .channelAdapter("${inboundEventChannelAdapter}")
                .xmlDeserializer()
                .fixedEventKey("myEvent")
                .xmlElementsMapDirectlyToPayload()
                .deploy();
        InboundChannelModel channelModel = (InboundChannelModel) repositoryService.getChannelModelByKey("xml-channel");
        repositoryService.createEventModelBuilder()
                .key("myEvent")
                .resourceName("myEvent.event")
                .payload("integerField", EventPayloadTypes.INTEGER)
                .payload("doubleField", EventPayloadTypes.DOUBLE)
                .payload("longField", EventPayloadTypes.LONG)
                .deploy();

        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, "<event><secretContent>"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Could not deserialize event to xml");
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, "<event><integerField>secretContent</integerField></event>"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The event field 'integerField' is not a valid integer");
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, "<event><doubleField>secretContent</doubleField></event>"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The event field 'doubleField' is not a valid double");
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, "<event><longField>secretContent</longField></event>"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The event field 'longField' is not a valid long");
    }

    @Test
    public void testReceiveEventWithInvalidHeaders() {
        setupTestChannel();
        InboundChannelModel channelModel = (InboundChannelModel) repositoryService.getChannelModelByKey("test-channel");
        repositoryService.createEventModelBuilder()
                .key("myEvent")
                .resourceName("myEvent.event")
                .header("integerHeader", EventPayloadTypes.INTEGER)
                .header("doubleHeader", EventPayloadTypes.DOUBLE)
                .header("longHeader", EventPayloadTypes.LONG)
                .deploy();

        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, new DefaultInboundEvent("{ \"type\": \"myEvent\" }",
                Map.of("integerHeader", "secretContent".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The event header 'integerHeader' is not a valid integer");
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, new DefaultInboundEvent("{ \"type\": \"myEvent\" }",
                Map.of("doubleHeader", "secretContent".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The event header 'doubleHeader' is not a valid double");
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().eventReceived(channelModel, new DefaultInboundEvent("{ \"type\": \"myEvent\" }",
                Map.of("longHeader", "secretContent".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The event header 'longHeader' is not a valid long");
    }

    @Test
    public void testSendEventWithoutUsableChannel() {
        EventInstance eventInstance = new EventInstanceImpl("customer", Collections.emptyList());
        InboundChannelModel inboundChannel = new InboundChannelModel();
        inboundChannel.setKey("inbound");
        OutboundChannelModel channelWithoutAdapter = new OutboundChannelModel();
        channelWithoutAdapter.setKey("withoutAdapter");
        channelWithoutAdapter.setOutboundEventProcessingPipeline((OutboundEventProcessingPipeline<String>) event -> "event");

        assertSendFails(eventInstance, Collections.emptyList(), "No channel model set for outgoing EventInstance[eventKey=customer]");
        assertSendFails(eventInstance, Collections.singletonList(inboundChannel), "Channel inbound is not an outbound channel");
        assertSendFails(eventInstance, Collections.singletonList(channelWithoutAdapter), "Could not find an outbound channel adapter for channel withoutAdapter");
    }

    protected void assertSendFails(EventInstance eventInstance, Collection<ChannelModel> channels, String message) {
        assertThatThrownBy(() -> eventEngineConfiguration.getEventRegistry().sendEventOutbound(eventInstance, channels))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(message);
    }

    @Test
    public void testDeployChannelWithDelegateExpressionOfTheWrongType() {
        EventRepositoryService repositoryService = eventEngineConfiguration.getEventRepositoryService();

        assertInvalidDelegate(() -> repositoryService.createInboundChannelModelBuilder().key("wrong").resourceName("wrong.channel")
                .channelAdapter("${5}").jsonDeserializer().fixedEventKey("customer").jsonFieldsMapDirectlyToPayload().deploy());
        assertInvalidDelegate(() -> repositoryService.createInboundChannelModelBuilder().key("wrong").resourceName("wrong.channel")
                .jmsChannelAdapter("test").eventProcessingPipeline().delegateExpressionDeserializer("${5}").delegateExpressionKeyDetector("${5}")
                .fixedTenantId("tenant").payloadExtractor("${5}").deploy());
        assertInvalidDelegate(() -> repositoryService.createOutboundChannelModelBuilder().key("wrong").resourceName("wrong.channel")
                .channelAdapter("${5}").jsonSerializer().deploy());
        assertInvalidDelegate(() -> repositoryService.createOutboundChannelModelBuilder().key("wrong").resourceName("wrong.channel")
                .jmsChannelAdapter("test").eventProcessingPipeline().delegateExpressionSerializer("${5}").deploy());
    }

    protected void assertInvalidDelegate(ThrowableAssert.ThrowingCallable deploy) {
        assertThatThrownBy(deploy)
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageContaining("${5}")
                .hasMessageContaining("but resolved to class java.lang.Long");
    }

    @Test
    public void testDeployInboundChannelWithoutKeyDetection() {
        for (String type : new String[] { "json", "xml", "expression" }) {
            assertThatThrownBy(() -> eventEngineConfiguration.getEventRepositoryService().createDeployment()
                    .addChannelDefinition("wrong.channel", """
                            { "key": "wrong", "channelType": "inbound", "type": "jms", "deserializerType": "%s" }
                            """.formatted(type))
                    .deploy())
                    .isInstanceOf(FlowableIllegalArgumentException.class);
        }
    }
}

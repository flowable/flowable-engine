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
package org.flowable.eventregistry.spring.test.kafka;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.eventregistry.api.EventRegistry;
import org.flowable.eventregistry.api.EventRepositoryService;
import org.flowable.eventregistry.api.model.EventPayloadTypes;
import org.flowable.eventregistry.api.runtime.EventInstance;
import org.flowable.eventregistry.api.runtime.EventPayloadInstance;
import org.flowable.eventregistry.impl.runtime.EventInstanceImpl;
import org.flowable.eventregistry.impl.runtime.EventPayloadInstanceImpl;
import org.flowable.eventregistry.model.ChannelModel;
import org.flowable.eventregistry.model.EventPayload;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.test.context.TestPropertySource;

/**
 * @author Filip Hrisafov
 */
@KafkaEventTest
@TestPropertySource(properties = "test.eventregistry.channel-spel-enabled=true")
class KafkaChannelSpelExpressionLanguageTest {

    protected static final String TOPIC = "test-custom-partition-delegate-expression";

    @Autowired
    protected EventRegistry eventRegistry;

    @Autowired
    protected EventRepositoryService eventRepositoryService;

    @Autowired
    protected AdminClient adminClient;

    @Autowired
    protected ConsumerFactory<Object, Object> consumerFactory;

    @Autowired
    protected TestKafkaPartitionProvider kafkaPartitionProvider;

    @AfterEach
    void tearDown() throws Exception {
        kafkaPartitionProvider.clear();

        List<EventDeployment> deployments = eventRepositoryService.createDeploymentQuery().list();
        for (EventDeployment eventDeployment : deployments) {
            eventRepositoryService.deleteDeployment(eventDeployment.getId());
        }

        adminClient.deleteTopics(Collections.singleton(TOPIC)).all().get(30, TimeUnit.SECONDS);
    }

    @Test
    void spelExpressionLanguageResolvesDelegateExpressionToTheBean() throws Exception {
        adminClient.createTopics(Collections.singleton(new NewTopic(TOPIC, 5, (short) 1))).all().get(30, TimeUnit.SECONDS);

        kafkaPartitionProvider.setPartitionProvider(eventPayload -> 3);

        try (Consumer<Object, Object> consumer = consumerFactory.createConsumer("testSpelPartitionDelegateExpression", "testClientSpelPartitionDelegateExpression")) {
            consumer.subscribe(Collections.singleton(TOPIC));

            eventRepositoryService.createEventModelBuilder()
                .resourceName("testEvent.event")
                .key("customer")
                .correlationParameter("customer", EventPayloadTypes.STRING)
                .deploy();

            eventRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/eventregistry/spring/test/kafka/outboundCustomPartitionSpelDelegateExpression.channel")
                .deploy();

            ChannelModel channelModel = eventRepositoryService.getChannelModelByKey("customPartitionSpelDelegateExpression");
            Collection<EventPayloadInstance> payloadInstances = Collections.singletonList(
                new EventPayloadInstanceImpl(new EventPayload("customer", EventPayloadTypes.STRING), "kermit"));
            EventInstance event = new EventInstanceImpl("customer", payloadInstances);

            ConsumerRecords<Object, Object> records = consumer.poll(Duration.ofSeconds(2));
            assertThat(records).isEmpty();

            eventRegistry.sendEventOutbound(event, Collections.singleton(channelModel));

            records = consumer.poll(Duration.ofSeconds(2));
            assertThat(records)
                .hasSize(1)
                .first()
                .satisfies(record -> {
                    assertThatJson(record.value()).isEqualTo("{ customer: 'kermit' }");
                    assertThat(record.partition()).isEqualTo(3);
                });
        }
    }

}

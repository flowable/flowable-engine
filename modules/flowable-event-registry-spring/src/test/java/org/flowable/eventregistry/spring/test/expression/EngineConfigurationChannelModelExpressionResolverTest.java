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
package org.flowable.eventregistry.spring.test.expression;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.impl.el.VariableContainerWrapper;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.eventregistry.api.ChannelModelExpressionResolver;
import org.flowable.eventregistry.impl.channel.JuelChannelModelExpressionResolver;
import org.flowable.eventregistry.spring.SpringEventRegistryEngineConfiguration;
import org.flowable.eventregistry.spring.test.config.EventRegistryEngineTestConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.util.ClearSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Tests the expression resolver that a Spring built event registry engine configuration creates by default.
 *
 * @author Filip Hrisafov
 */
@SpringJUnitConfig(EngineConfigurationChannelModelExpressionResolverTest.TestConfiguration.class)
@TestPropertySource(properties = "application.test.queue=resolved-queue")
class EngineConfigurationChannelModelExpressionResolverTest {

    protected static final String SYSTEM_PROPERTY = "channelExpressionExecuted";

    @Autowired
    protected SpringEventRegistryEngineConfiguration engineConfiguration;

    @Test
    void defaultResolverIsJuelWithoutPropertyPlaceholders() {
        ChannelModelExpressionResolver resolver = engineConfiguration.getChannelModelExpressionResolver();

        assertThat(resolver).isInstanceOf(JuelChannelModelExpressionResolver.class);
        assertThat(resolver.resolve("${environment.getRequiredProperty('application.test.queue')}-${customPropertiesBean.getProperty('custom-bean-customer')}",
                new VariableContainerWrapper(Map.of()))).isEqualTo("resolved-queue-custom-bean-customer");
        assertThat(resolver.resolve("${application.test.queue}", new VariableContainerWrapper(Map.of("application", Map.of("test", Map.of("queue", "fromVariable"))))))
                .isEqualTo("fromVariable");
        assertThatThrownBy(() -> resolver.resolve("${application.test.queue}", new VariableContainerWrapper(Map.of())))
                .isInstanceOf(FlowableException.class)
                .hasMessageContaining("Unknown property used in expression: ${application.test.queue}");
    }

    @Test
    @ClearSystemProperty(key = SYSTEM_PROPERTY)
    void defaultResolverDoesNotEvaluateSpel() {
        ChannelModelExpressionResolver resolver = engineConfiguration.getChannelModelExpressionResolver();

        assertThatThrownBy(() -> resolver.resolve("#{T(java.lang.System).setProperty('" + SYSTEM_PROPERTY + "', 'executed')}",
                new VariableContainerWrapper(Map.of())))
                .isInstanceOf(FlowableIllegalStateException.class)
                .hasCauseInstanceOf(ELException.class);
        assertThat(System.getProperty(SYSTEM_PROPERTY)).isNull();
    }

    @Configuration(proxyBeanMethods = false)
    @Import(EventRegistryEngineTestConfiguration.class)
    static class TestConfiguration {

        @Bean
        static PropertySourcesPlaceholderConfigurer propertySourcesPlaceholderConfigurer() {
            return new PropertySourcesPlaceholderConfigurer();
        }
    }

}

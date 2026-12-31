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

import java.util.Map;
import java.util.Properties;

import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.cfg.SpringBeanFactoryProxyMap;
import org.flowable.common.engine.impl.el.DefaultExpressionManager;
import org.flowable.common.engine.impl.el.VariableContainerWrapper;
import org.flowable.eventregistry.api.ChannelModelExpressionResolver;
import org.flowable.eventregistry.impl.channel.JuelChannelModelExpressionResolver;
import org.flowable.eventregistry.spring.SpelChannelModelExpressionResolver;
import org.flowable.eventregistry.spring.test.config.CustomPropertiesBean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * @author Filip Hrisafov
 */
@SpringJUnitConfig(SpringChannelModelExpressionResolverTest.TestConfiguration.class)
class SpringChannelModelExpressionResolverTest {

    @Autowired
    protected ApplicationContext applicationContext;

    @Autowired
    protected CustomPropertiesBean customPropertiesBean;

    @Test
    void juelTreatsDollarAsJuel() {
        Object result = juelResolver().resolve("${customPropertiesBean}", container());

        assertThat(result).isSameAs(customPropertiesBean);
    }

    @Test
    void spelKeepsOldBehaviour() {
        ChannelModelExpressionResolver resolver = new SpelChannelModelExpressionResolver(beanFactory());

        assertThat(resolver.resolve("#{@customPropertiesBean.getProperty('custom-bean-customer')}", container()))
                .isEqualTo("custom-bean-customer");
        assertThat(resolver.resolve("${application.test.queue}", container())).isEqualTo("resolved-queue");
    }

    @Test
    void spelKeepsTypedResult() {
        ChannelModelExpressionResolver resolver = new SpelChannelModelExpressionResolver(beanFactory());

        assertThat(resolver.resolve("#{@customPropertiesBean}", container())).isSameAs(customPropertiesBean);
    }

    protected ChannelModelExpressionResolver juelResolver() {
        DefaultExpressionManager expressionManager = new DefaultExpressionManager(new SpringBeanFactoryProxyMap(applicationContext));
        return new JuelChannelModelExpressionResolver(expressionManager);
    }

    protected ConfigurableListableBeanFactory beanFactory() {
        return (ConfigurableListableBeanFactory) applicationContext.getAutowireCapableBeanFactory();
    }

    protected VariableContainer container() {
        return new VariableContainerWrapper(Map.of());
    }

    @Configuration(proxyBeanMethods = false)
    static class TestConfiguration {

        @Bean
        static PropertySourcesPlaceholderConfigurer propertySourcesPlaceholderConfigurer() {
            PropertySourcesPlaceholderConfigurer configurer = new PropertySourcesPlaceholderConfigurer();
            Properties properties = new Properties();
            properties.setProperty("application.test.queue", "resolved-queue");
            configurer.setProperties(properties);
            return configurer;
        }

        @Bean
        CustomPropertiesBean customPropertiesBean() {
            return new CustomPropertiesBean();
        }
    }

}

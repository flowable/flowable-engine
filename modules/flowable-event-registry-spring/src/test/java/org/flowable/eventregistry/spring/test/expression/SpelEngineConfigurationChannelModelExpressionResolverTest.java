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

import org.flowable.eventregistry.spring.SpelChannelModelExpressionResolver;
import org.flowable.eventregistry.spring.SpringEventRegistryEngineConfiguration;
import org.flowable.eventregistry.spring.test.config.EventRegistryEngineTestConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * @author Filip Hrisafov
 */
@SpringJUnitConfig(EventRegistryEngineTestConfiguration.class)
@TestPropertySource(properties = "test.eventregistry.channel-spel-enabled=true")
class SpelEngineConfigurationChannelModelExpressionResolverTest {

    @Autowired
    protected SpringEventRegistryEngineConfiguration engineConfiguration;

    @Test
    void spelLanguageCreatesSpelResolver() {
        assertThat(engineConfiguration.getChannelModelExpressionResolver()).isInstanceOf(SpelChannelModelExpressionResolver.class);
    }

}

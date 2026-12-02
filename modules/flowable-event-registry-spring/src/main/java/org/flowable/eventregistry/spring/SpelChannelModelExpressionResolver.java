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
package org.flowable.eventregistry.spring;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.eventregistry.api.ChannelModelExpressionResolver;
import org.springframework.beans.factory.config.BeanExpressionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;

/**
 * A {@link ChannelModelExpressionResolver} that resolves the expressions with the Spring Expression Language (SpEL).
 * The variable container is ignored, the expressions are evaluated against the bean factory.
 * Spring property placeholders are resolved first and the resulting text is then evaluated once as an expression.
 *
 * @author Filip Hrisafov
 */
public class SpelChannelModelExpressionResolver implements ChannelModelExpressionResolver {

    protected final ConfigurableBeanFactory beanFactory;

    /**
     * @param beanFactory the bean factory used for resolving the placeholders and evaluating the expressions
     */
    public SpelChannelModelExpressionResolver(ConfigurableBeanFactory beanFactory) {
        if (beanFactory.getBeanExpressionResolver() == null) {
            throw new FlowableException("The SpEL channel expression language requires a bean expression resolver in the bean factory, but none is configured");
        }
        this.beanFactory = beanFactory;
    }

    @Override
    public Object resolve(String text, VariableContainer variableContainer) {
        if (text == null || text.isBlank()) {
            return text;
        }

        String resolvedText = beanFactory.resolveEmbeddedValue(text);
        return beanFactory.getBeanExpressionResolver().evaluate(resolvedText, new BeanExpressionContext(beanFactory, null));
    }

}

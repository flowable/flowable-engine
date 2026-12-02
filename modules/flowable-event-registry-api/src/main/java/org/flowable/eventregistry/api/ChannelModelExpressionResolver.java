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
package org.flowable.eventregistry.api;

import org.flowable.common.engine.api.variable.VariableContainer;

/**
 * Resolves the expressions that can be used in the text values of a channel model.
 *
 * @author Filip Hrisafov
 */
public interface ChannelModelExpressionResolver {

    /**
     * Resolve the given text of a channel model.
     * A {@code null} or blank text is returned unchanged.
     * A text without an expression resolves to that text.
     * A text that is a single expression resolves to the typed value of the expression.
     * A text that mixes literal text and expressions resolves to a {@link String}.
     *
     * @param text the text to resolve, may be {@code null}
     * @param variableContainer the container used to resolve the variables of the expression
     * @return the resolved value
     */
    Object resolve(String text, VariableContainer variableContainer);

}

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
package org.flowable.common.engine.impl.javax.el;

import java.io.Serial;

/**
 * Thrown when a value cannot be converted to the type that is needed by an expression.
 * The message contains the value, the types can be used to describe the failure without it.
 */
public class ELCoercionException extends ELException {

    @Serial
    private static final long serialVersionUID = 1L;

    protected final Class<?> sourceType;
    protected final Class<?> targetType;

    public ELCoercionException(String message, Class<?> sourceType, Class<?> targetType, Throwable cause) {
        super(message, cause);
        this.sourceType = sourceType;
        this.targetType = targetType;
    }

    public Class<?> getSourceType() {
        return sourceType;
    }

    public Class<?> getTargetType() {
        return targetType;
    }
}

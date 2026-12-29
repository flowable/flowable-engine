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
package org.flowable.common.engine.api;

/**
 * This exception is thrown when a valid request conflicts with a state that someone else can change,
 * e.g. an instance that is suspended, that is already claimed or that already exists.
 */
public class FlowableConflictException extends FlowableException {

    private static final long serialVersionUID = 1L;

    public FlowableConflictException(String message) {
        super(message);
    }

    public FlowableConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}

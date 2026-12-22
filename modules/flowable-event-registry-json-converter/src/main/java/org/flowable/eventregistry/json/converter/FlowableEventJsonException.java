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
package org.flowable.eventregistry.json.converter;

public class FlowableEventJsonException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public static final String PROBLEM_CHANNEL_KEY_DETECTION_MISSING = "channel-key-detection-missing";
    public static final String PROBLEM_CHANNEL_DESERIALIZER_EXPRESSION_MISSING = "channel-deserializer-expression-missing";
    public static final String PROBLEM_CHANNEL_DESERIALIZER_TYPE_UNSUPPORTED = "channel-deserializer-type-unsupported";
    public static final String PROBLEM_CHANNEL_SERIALIZER_TYPE_UNSUPPORTED = "channel-serializer-type-unsupported";
    public static final String PROBLEM_CHANNEL_TYPE_UNSUPPORTED = "channel-type-unsupported";

    protected String problem;
    protected String elementId;
    protected String definitionKey;
    protected String definitionName;

    public FlowableEventJsonException(String message, Throwable cause) {
        super(message, cause);
    }

    public FlowableEventJsonException(String message) {
        super(message);
    }

    /**
     * @param problem the code of the problem
     * @param elementId the name of the JSON property which the problem is about
     */
    public FlowableEventJsonException(String message, String problem, String elementId, String definitionKey, String definitionName) {
        super(message);
        this.problem = problem;
        this.elementId = elementId;
        this.definitionKey = definitionKey;
        this.definitionName = definitionName;
    }

    public String getProblem() {
        return problem;
    }

    public String getElementId() {
        return elementId;
    }

    public String getDefinitionKey() {
        return definitionKey;
    }

    public String getDefinitionName() {
        return definitionName;
    }
}

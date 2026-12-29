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
 * The stable codes used for {@link FlowableException#getFailureCode()} and {@link FlowableFailureDetail#getCode()}.
 */
public interface FlowableFailureCodes {

    String VALIDATION_FAILED = "VALIDATION_FAILED";
    String DEFINITION_MALFORMED = "DEFINITION_MALFORMED";
    String EXPRESSION_FAILED = "EXPRESSION_FAILED";
    String SCRIPT_FAILED = "SCRIPT_FAILED";
    String DECISION_FAILED = "DECISION_FAILED";
    String BUSINESS_ERROR_UNHANDLED = "BUSINESS_ERROR_UNHANDLED";

    /**
     * An instance cannot continue because of the way its definition is modeled.
     */
    String EXECUTION_FAILED = "EXECUTION_FAILED";

    /**
     * Only used by the REST API: there is no endpoint at the requested URL.
     */
    String ENDPOINT_NOT_FOUND = "ENDPOINT_NOT_FOUND";

    String DETAIL_EXPRESSION_UNKNOWN_PROPERTY = "expression-unknown-property";
    String DETAIL_EXPRESSION_UNKNOWN_METHOD = "expression-unknown-method";
    String DETAIL_EXPRESSION_SYNTAX = "expression-syntax";
    String DETAIL_EXPRESSION_EVALUATION = "expression-evaluation";
    String DETAIL_EXPRESSION_INVOCATION_FAILED = "expression-invocation-failed";
    String DETAIL_EXPRESSION_NOT_BOOLEAN = "expression-not-boolean";
    String DETAIL_SCRIPT_SYNTAX = "script-syntax";
    String DETAIL_SCRIPT_ERROR = "script-error";
    String DETAIL_SCRIPT_NOT_BOOLEAN = "script-not-boolean";
    String DETAIL_SCRIPT_LIMIT_EXCEEDED = "script-limit-exceeded";
    String DETAIL_SCRIPT_INVOCATION_FAILED = "script-invocation-failed";
    String DETAIL_DECISION_HIT_POLICY_VIOLATED = "decision-hit-policy-violated";
    String DETAIL_DECISION_UNSUPPORTED_CONFIGURATION = "decision-unsupported-configuration";
    String DETAIL_BUSINESS_ERROR_UNHANDLED = "business-error-unhandled";
    String DETAIL_NO_OUTGOING_SEQUENCE_FLOW = "no-outgoing-sequence-flow";
    String DETAIL_TIMER_INVALID = "timer-invalid";
    String DETAIL_CLASS_NOT_FOUND = "class-not-found";
    String DETAIL_XML_NOT_WELL_FORMED = "xml-not-well-formed";
    String DETAIL_JSON_NOT_WELL_FORMED = "json-not-well-formed";
    String DETAIL_DUPLICATE_DEFINITION_KEY = "duplicate-definition-key";
    String DETAIL_DEFINITION_KEY_MISSING = "definition-key-missing";
}

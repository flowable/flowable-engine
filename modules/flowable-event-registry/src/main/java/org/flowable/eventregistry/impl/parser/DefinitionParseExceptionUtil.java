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
package org.flowable.eventregistry.impl.parser;

import java.util.Collections;
import java.util.regex.Pattern;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.eventregistry.json.converter.FlowableEventJsonException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.InputCoercionException;
import tools.jackson.core.exc.StreamReadException;

/**
 * Creates the exception for a definition JSON which cannot be parsed. A problem in the definition is a client error
 * with failure details. The details never contain values from the definition JSON, apart from the ones in the messages
 * of the channel model checks.
 */
public class DefinitionParseExceptionUtil {

    protected static final String UNEXPECTED_STRUCTURE_MESSAGE = "The JSON does not have the expected structure";

    /** Jackson quotes the token which it does not recognize, i.e. a part of the JSON. */
    protected static final Pattern UNRECOGNIZED_TOKEN = Pattern.compile("^Unrecognized token '.*?':", Pattern.DOTALL);

    /** The start of the reference to the source which Jackson puts in some messages, it can contain an excerpt of the JSON. */
    protected static final String SOURCE_REFERENCE_START = "[Source";

    protected DefinitionParseExceptionUtil() {
    }

    /**
     * @param definitionType channel or event
     */
    public static FlowableException createParseException(String definitionType, Exception e) {
        String message = "Error parsing " + definitionType + " definition JSON";
        if (e instanceof FlowableEventJsonException jsonException) {
            if (jsonException.getProblem() != null) {
                FlowableFailureDetail detail = new FlowableFailureDetail(jsonException.getProblem(), jsonException.getMessage());
                detail.setDefinition(new FlowableFailureDefinition(null, jsonException.getDefinitionKey(), jsonException.getDefinitionName(), definitionType));
                detail.setElement(new FlowableFailureElement(jsonException.getElementId(), null));
                return createClientException(message + ": " + jsonException.getMessage(), e, FlowableFailureCodes.VALIDATION_FAILED, detail);

            } else if (jsonException.getCause() instanceof JacksonException jacksonException) {
                String reason = getReason(jacksonException);
                FlowableFailureDetail detail = new FlowableFailureDetail(FlowableFailureCodes.DETAIL_JSON_NOT_WELL_FORMED, reason);
                detail.setDefinition(new FlowableFailureDefinition(null, null, null, definitionType));
                return createClientException(message + ": " + reason, e, FlowableFailureCodes.DEFINITION_MALFORMED, detail);
            }
        }
        return new FlowableException(message, e);
    }

    protected static String getReason(JacksonException e) {
        // Only the messages about the syntax are used, the others can quote values from the JSON
        if (e instanceof StreamReadException && !(e instanceof InputCoercionException)) {
            String reason = UNRECOGNIZED_TOKEN.matcher(e.getOriginalMessage()).replaceFirst("Unrecognized token:");
            reason = removeSourceReference(reason);
            if (!reason.contains(SOURCE_REFERENCE_START)) {
                return reason;
            }
        }
        return UNEXPECTED_STRUCTURE_MESSAGE;
    }

    /**
     * Removes everything from the parenthesis with the source reference. The end of it cannot be determined,
     * since the excerpt of the JSON can contain any character.
     */
    protected static String removeSourceReference(String message) {
        int sourceReference = message.indexOf(SOURCE_REFERENCE_START);
        int parenthesis = message.lastIndexOf('(', sourceReference);
        if (sourceReference < 0 || parenthesis < 0) {
            return message;
        }
        return message.substring(0, parenthesis).trim();
    }

    protected static FlowableIllegalArgumentException createClientException(String message, Exception cause, String failureCode,
            FlowableFailureDetail detail) {

        FlowableIllegalArgumentException exception = new FlowableIllegalArgumentException(message, cause);
        exception.setFailureCode(failureCode);
        exception.setFailureDetails(Collections.singletonList(detail));
        return exception;
    }
}

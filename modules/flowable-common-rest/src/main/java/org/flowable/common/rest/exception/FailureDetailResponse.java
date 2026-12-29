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
package org.flowable.common.rest.exception;

import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

@JsonInclude(Include.NON_NULL)
public class FailureDetailResponse {

    protected String code;
    protected String message;
    protected Integer line;
    protected Integer column;
    protected DefinitionResponse definition;
    protected ElementResponse element;

    public FailureDetailResponse(FlowableFailureDetail detail) {
        this.code = detail.getCode();
        this.message = detail.getMessage();
        this.line = detail.getLine();
        this.column = detail.getColumn();
        if (detail.getDefinition() != null) {
            this.definition = new DefinitionResponse(detail.getDefinition());
        }
        if (detail.getElement() != null) {
            this.element = new ElementResponse(detail.getElement());
        }
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public Integer getLine() {
        return line;
    }

    public Integer getColumn() {
        return column;
    }

    public DefinitionResponse getDefinition() {
        return definition;
    }

    public ElementResponse getElement() {
        return element;
    }

    @JsonInclude(Include.NON_NULL)
    public static class DefinitionResponse {

        protected String id;
        protected String key;
        protected String name;
        protected String type;

        public DefinitionResponse(FlowableFailureDefinition definition) {
            this.id = definition.getId();
            this.key = definition.getKey();
            this.name = definition.getName();
            this.type = definition.getType();
        }

        public String getId() {
            return id;
        }

        public String getKey() {
            return key;
        }

        public String getName() {
            return name;
        }

        public String getType() {
            return type;
        }
    }

    @JsonInclude(Include.NON_NULL)
    public static class ElementResponse {

        protected String id;
        protected String name;

        public ElementResponse(FlowableFailureElement element) {
            this.id = element.getId();
            this.name = element.getName();
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }
    }
}

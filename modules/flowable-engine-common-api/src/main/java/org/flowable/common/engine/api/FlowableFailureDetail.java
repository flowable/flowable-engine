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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * A single detail of the failure described by a {@link FlowableException}.
 */
public class FlowableFailureDetail implements Serializable {

    private static final long serialVersionUID = 1L;

    protected String code;
    protected String message;
    protected Integer line;
    protected Integer column;
    protected FlowableFailureDefinition definition;
    protected FlowableFailureElement element;

    public FlowableFailureDetail(String code, String message) {
        this.code = code;
        this.message = message;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    /**
     * What is wrong, for the person who works on the definition. That person does not need access to the logs, so the message can be returned to a client.
     * <p>
     * It can quote what is in the definition, for example an expression or a name, and the message of an error that a script throws.
     * The code that creates the message must not add variable values, secrets, paths on the server or the names of Java classes to it.
     */
    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    /**
     * The line in a script or an expression, starting at 1. It is never a line in the XML of a definition.
     * Whitespace around an expression is not counted.
     */
    public Integer getLine() {
        return line;
    }

    public void setLine(Integer line) {
        this.line = line;
    }

    /**
     * The column in the {@link #getLine() line}, starting at 1.
     */
    public Integer getColumn() {
        return column;
    }

    public void setColumn(Integer column) {
        this.column = column;
    }

    public FlowableFailureDefinition getDefinition() {
        return definition;
    }

    public void setDefinition(FlowableFailureDefinition definition) {
        this.definition = definition;
    }

    public FlowableFailureElement getElement() {
        return element;
    }

    public void setElement(FlowableFailureElement element) {
        this.element = element;
    }

    @Override
    public String toString() {
        List<String> location = new ArrayList<>();
        if (line != null) {
            location.add("line " + line);
        }
        if (column != null) {
            location.add("column " + column);
        }
        if (element != null) {
            location.add("element '" + element.getId() + "'");
        }
        if (definition != null) {
            location.add(definition.getType() + " definition '" + definition.getKey() + "'");
        }
        return location.isEmpty() ? message : message + " (" + String.join(", ", location) + ")";
    }
}

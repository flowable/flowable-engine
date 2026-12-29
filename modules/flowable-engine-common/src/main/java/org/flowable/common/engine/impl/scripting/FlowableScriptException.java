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
package org.flowable.common.engine.impl.scripting;

import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.ScriptLocation;

/**
 * Thrown by a {@link FlowableScriptEngine} when the evaluation of a script fails.
 * <p>
 * A script engine that can describe the failure sets the failure detail code, and optionally a message, the line and the column.
 * They are part of the failure details, see {@link FlowableFailureDetail#getMessage()} for what the message can contain.
 *
 * @author Filip Hrisafov
 */
public class FlowableScriptException extends Exception implements ScriptLocation {

    protected String failureDetailCode;
    protected String failureMessage;
    protected Integer line;
    protected Integer column;

    public FlowableScriptException(String message) {
        super(message);
    }

    public FlowableScriptException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * The code of the failure detail, see {@link FlowableFailureCodes}.
     * Without a code the failure message, the line and the column are not used.
     */
    public String getFailureDetailCode() {
        return failureDetailCode;
    }

    public void setFailureDetailCode(String failureDetailCode) {
        this.failureDetailCode = failureDetailCode;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    public void setFailureMessage(String failureMessage) {
        this.failureMessage = failureMessage;
    }

    @Override
    public Integer getLine() {
        return line;
    }

    public void setLine(Integer line) {
        this.line = line;
    }

    @Override
    public Integer getColumn() {
        return column;
    }

    public void setColumn(Integer column) {
        this.column = column;
    }
}

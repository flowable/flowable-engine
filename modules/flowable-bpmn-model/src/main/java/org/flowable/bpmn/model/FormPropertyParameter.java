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
package org.flowable.bpmn.model;

public class FormPropertyParameter extends BaseElement {

    protected String value;
    protected String variable;

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getVariable() {
        return variable;
    }

    public void setVariable(String variable) {
        this.variable = variable;
    }

    @Override
    public FormPropertyParameter clone() {
        FormPropertyParameter clone = new FormPropertyParameter();
        clone.setValues(this);
        return clone;
    }

    public void setValues(FormPropertyParameter otherValue) {
        super.setValues(otherValue);
        setValue(otherValue.getValue());
        setVariable(otherValue.getVariable());
    }
}

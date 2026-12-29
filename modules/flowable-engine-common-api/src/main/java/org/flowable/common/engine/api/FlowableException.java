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

import java.util.Collections;
import java.util.List;

/**
 * Runtime exception that is the superclass of all Flowable exceptions.
 * 
 * @author Tom Baeyens
 */
public class FlowableException extends RuntimeException {

    private static final long serialVersionUID = 1L;
  
    protected boolean isLogged;
    protected boolean reduceLogLevel;
    protected String failureCode;
    protected List<FlowableFailureDetail> failureDetails;

    public FlowableException(String message, Throwable cause) {
        super(message, cause);
    }
    
    public FlowableException(String message) {
        super(message);
    }

    public boolean isLogged() {
        return isLogged;
    }

    public void setLogged(boolean isLogged) {
        this.isLogged = isLogged;
    }

    public boolean isReduceLogLevel() {
        return reduceLogLevel;
    }

    public void setReduceLogLevel(boolean reduceLogLevel) {
        this.reduceLogLevel = reduceLogLevel;
    }

    /**
     * A stable code for the kind of failure, see {@link FlowableFailureCodes}. Can be null.
     */
    public String getFailureCode() {
        return failureCode;
    }

    public void setFailureCode(String failureCode) {
        this.failureCode = failureCode;
    }

    /**
     * The details of the failure, never null.
     */
    public List<FlowableFailureDetail> getFailureDetails() {
        return failureDetails != null ? failureDetails : Collections.emptyList();
    }

    public void setFailureDetails(List<FlowableFailureDetail> failureDetails) {
        this.failureDetails = failureDetails;
    }

    /**
     * Contains the failure details, so that they are in every stack trace, for example in the one of a failed job.
     */
    @Override
    public String toString() {
        if (failureCode == null) {
            return super.toString();
        }
        StringBuilder text = new StringBuilder(super.toString()).append(" [").append(failureCode).append(']');
        for (FlowableFailureDetail detail : getFailureDetails()) {
            text.append("\n    - ").append(detail);
        }
        return text.toString();
    }

}

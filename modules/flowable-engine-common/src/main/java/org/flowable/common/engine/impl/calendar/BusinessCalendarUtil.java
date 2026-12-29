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
package org.flowable.common.engine.impl.calendar;

import java.util.Date;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;

public class BusinessCalendarUtil {

    /**
     * Resolves the due date for a time cycle of the engine configuration. An invalid one is not a mistake of the client,
     * and unlike a value of a model it can be in the message.
     *
     * @param propertyName the name of the engine configuration property
     */
    public static Date resolveConfiguredTimeCycle(BusinessCalendarManager businessCalendarManager, String timeCycle, String propertyName) {
        BusinessCalendar businessCalendar = businessCalendarManager.getBusinessCalendar(CycleBusinessCalendar.NAME);
        try {
            return businessCalendar.resolveDuedate(timeCycle);
        } catch (FlowableIllegalArgumentException e) {
            throw new FlowableException("The time cycle '" + timeCycle + "' of the engine configuration property " + propertyName + " is not valid", e);
        }
    }

}

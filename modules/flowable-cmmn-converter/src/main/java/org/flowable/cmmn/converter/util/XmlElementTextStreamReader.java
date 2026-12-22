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
package org.flowable.cmmn.converter.util;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;

/**
 * Reads the text of an element as {@link XMLStreamReader#getElementText()} describes it. When the text can't be read although the XML is well formed,
 * e.g. because of a child element, then the {@link XMLStreamException} has a nested exception.
 * This is the difference to XML which is not well formed, see {@link XmlSchemaValidation#getFailureDetails(Throwable)}.
 */
public class XmlElementTextStreamReader extends StreamReaderDelegate {

    public XmlElementTextStreamReader(XMLStreamReader reader) {
        super(reader);
    }

    @Override
    public String getElementText() throws XMLStreamException {
        if (!isStartElement()) {
            throw createElementTextException("The text of an element can only be read at its start");
        }
        String elementName = getLocalName();
        StringBuilder text = new StringBuilder();
        int eventType = next();
        while (eventType != END_ELEMENT) {
            switch (eventType) {
                case CHARACTERS, CDATA, SPACE, ENTITY_REFERENCE -> text.append(getText());
                case PROCESSING_INSTRUCTION, COMMENT -> {
                    // Not part of the text
                }
                default -> throw createElementTextException("Element '" + elementName + "' can only have text, but it has a child element");
            }
            eventType = next();
        }
        return text.toString();
    }

    protected XMLStreamException createElementTextException(String message) {
        return new XMLStreamException(message, getLocation(), new IllegalStateException(message));
    }
}

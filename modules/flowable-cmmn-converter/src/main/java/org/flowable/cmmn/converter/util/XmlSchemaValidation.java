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

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;
import javax.xml.transform.Source;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stax.StAXSource;
import javax.xml.validation.Schema;
import javax.xml.validation.Validator;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.xml.sax.Attributes;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.XMLFilterImpl;

/**
 * Validates the XML of a definition against its schema. All schema errors are collected, together with the element they are in,
 * instead of stopping at the first one.
 */
public class XmlSchemaValidation {

    protected static final int MAX_FAILURE_DETAILS = 100;

    protected static final String CODE_SCHEMA_VIOLATION = "xml-schema-violation";

    /** The location which the JDK puts in front of, and Woodstox behind, the message of an {@link XMLStreamException}. */
    protected static final Pattern LOCATION_IN_MESSAGE = Pattern.compile("^ParseError at \\[row,col]:\\[[^]]*]\\s*Message: |\\n at \\[row,col.*", Pattern.DOTALL);

    protected XmlSchemaValidation() {
    }

    /**
     * @param definitionType the type of the definitions in the XML, e.g. bpmn
     * @param definitionElements the local names of the elements which are a definition, e.g. process
     */
    public static void validate(Schema schema, InputStream inputStream, String definitionType, String... definitionElements) throws Exception {
        SchemaErrorCollector errorCollector = new SchemaErrorCollector(definitionType, definitionElements);
        validate(schema, new SAXSource(new ElementTrackingFilter(createXmlReader(), errorCollector), new InputSource(inputStream)), errorCollector);
    }

    /**
     * The entity handling is up to the given reader.
     *
     * @param definitionType the type of the definitions in the XML, e.g. bpmn
     * @param definitionElements the local names of the elements which are a definition, e.g. process
     */
    public static void validate(Schema schema, XMLStreamReader reader, String definitionType, String... definitionElements) throws Exception {
        SchemaErrorCollector errorCollector = new SchemaErrorCollector(definitionType, definitionElements);
        validate(schema, new StAXSource(new ElementTrackingStreamReader(reader, errorCollector)), errorCollector);
    }

    protected static void validate(Schema schema, Source source, SchemaErrorCollector errorCollector) throws Exception {
        Validator validator = schema.newValidator();
        validator.setErrorHandler(errorCollector);
        try {
            validator.validate(source);
        } catch (Exception e) {
            if (errorCollector.failureDetails.isEmpty()) {
                throw e;
            }
            if (!errorCollector.isFull()) {
                errorCollector.failureDetails.addAll(getFailureDetails(e));
            }
        }

        if (!errorCollector.failureDetails.isEmpty()) {
            throw errorCollector.createException();
        }
    }

    /**
     * The failure details for the schema errors, or for the XML which is not well formed, that caused the given exception.
     * They are empty when the exception has another cause.
     */
    public static List<FlowableFailureDetail> getFailureDetails(Throwable e) {
        Throwable current = e;
        while (current != null) {
            if (current instanceof SchemaViolationException schemaViolationException) {
                return schemaViolationException.failureDetails;

            } else if (current instanceof XMLStreamException xmlStreamException) {
                // When there is a nested exception then that one is the reason, e.g. the XML could not be read
                if (xmlStreamException.getNestedException() == null) {
                    String message = xmlStreamException.getMessage();
                    return createNotWellFormedDetails(message != null ? LOCATION_IN_MESSAGE.matcher(message).replaceAll("") : null);
                }
                current = xmlStreamException.getNestedException();

            } else if (current instanceof SAXParseException saxParseException) {
                // The XML of a definition is parsed from a stream, only a problem in the schema itself has a system id
                if (saxParseException.getException() == null && saxParseException.getSystemId() == null) {
                    return createNotWellFormedDetails(saxParseException.getMessage());
                }
                current = saxParseException.getException();

            } else {
                current = current.getCause();
            }
        }
        return Collections.emptyList();
    }

    protected static List<FlowableFailureDetail> createNotWellFormedDetails(String message) {
        return Collections.singletonList(new FlowableFailureDetail(FlowableFailureCodes.DETAIL_XML_NOT_WELL_FORMED,
                message != null ? message : "The XML is not well formed"));
    }

    protected static XMLReader createXmlReader() throws ParserConfigurationException, SAXException {
        // The parser of the JDK, one from the classpath might not support the features
        SAXParserFactory factory = SAXParserFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        // The XML is not trusted: limit the entity expansion and never access anything outside of the XML itself.
        // A DOCTYPE is still allowed.
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return factory.newSAXParser().getXMLReader();
    }

    /**
     * Collects the schema errors with the location from the elements which are open when the error is reported.
     */
    protected static class SchemaErrorCollector implements ErrorHandler {

        protected final String definitionType;
        protected final List<String> definitionElements;
        /** The innermost element is the first one. */
        protected final Deque<OpenElement> openElements = new ArrayDeque<>();
        protected final List<FlowableFailureDetail> failureDetails = new ArrayList<>();
        protected SAXParseException firstError;

        protected SchemaErrorCollector(String definitionType, String... definitionElements) {
            this.definitionType = definitionType;
            this.definitionElements = Arrays.asList(definitionElements);
        }

        protected void startElement(String localName, String id, String name) {
            openElements.push(new OpenElement(localName, id, name));
        }

        protected void endElement() {
            openElements.pop();
        }

        protected boolean isFull() {
            return failureDetails.size() >= MAX_FAILURE_DETAILS;
        }

        protected SchemaViolationException createException() {
            return new SchemaViolationException(firstError, failureDetails);
        }

        @Override
        public void warning(SAXParseException exception) {
            // Same as without an error handler
        }

        @Override
        public void error(SAXParseException exception) throws SAXException {
            if (firstError == null) {
                firstError = exception;
            }
            failureDetails.add(createFailureDetail(exception.getMessage() != null ? exception.getMessage() : "The XML does not match the schema"));
            if (isFull()) {
                // There is no need to look at the rest of the XML
                throw createException();
            }
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }

        protected FlowableFailureDetail createFailureDetail(String message) {
            FlowableFailureDetail detail = new FlowableFailureDetail(CODE_SCHEMA_VIOLATION, message);
            int codeEnd = message.indexOf(": ");
            if (message.startsWith("cvc-") && codeEnd > 0) {
                detail.setCode(message.substring(0, codeEnd));
                detail.setMessage(message.substring(codeEnd + 2));
            }

            int depth = openElements.size();
            for (OpenElement openElement : openElements) {
                depth--;
                if (depth == 0) {
                    // The root element is neither a definition nor an element of it
                    break;
                }
                if (depth == 1 && definitionElements.contains(openElement.localName)) {
                    detail.setDefinition(new FlowableFailureDefinition(null, openElement.id, openElement.name, definitionType));
                } else if (detail.getElement() == null && StringUtils.isNotEmpty(openElement.id)) {
                    detail.setElement(new FlowableFailureElement(openElement.id, openElement.name));
                }
            }
            return detail;
        }
    }

    protected static class OpenElement {

        protected final String localName;
        protected final String id;
        protected final String name;

        protected OpenElement(String localName, String id, String name) {
            this.localName = localName;
            this.id = id;
            this.name = name;
        }
    }

    /**
     * An element is tracked from before its start until after its end is passed to the validator.
     */
    protected static class ElementTrackingFilter extends XMLFilterImpl {

        protected final SchemaErrorCollector errorCollector;

        protected ElementTrackingFilter(XMLReader parent, SchemaErrorCollector errorCollector) {
            super(parent);
            this.errorCollector = errorCollector;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
            errorCollector.startElement(localName, attributes.getValue("", "id"), attributes.getValue("", "name"));
            super.startElement(uri, localName, qName, attributes);
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            super.endElement(uri, localName, qName);
            errorCollector.endElement();
        }
    }

    /**
     * An element is tracked from when the reader is at its start until the reader has moved past its end.
     */
    protected static class ElementTrackingStreamReader extends StreamReaderDelegate {

        protected final SchemaErrorCollector errorCollector;

        protected ElementTrackingStreamReader(XMLStreamReader reader, SchemaErrorCollector errorCollector) {
            super(reader);
            this.errorCollector = errorCollector;
            if (isStartElement()) {
                trackStartElement();
            }
        }

        @Override
        public int next() throws XMLStreamException {
            if (isEndElement()) {
                errorCollector.endElement();
            }
            int eventType = super.next();
            if (eventType == START_ELEMENT) {
                trackStartElement();
            }
            return eventType;
        }

        protected void trackStartElement() {
            errorCollector.startElement(getLocalName(), getUnqualifiedAttribute("id"), getUnqualifiedAttribute("name"));
        }

        protected String getUnqualifiedAttribute(String localName) {
            for (int i = 0; i < getAttributeCount(); i++) {
                // Looking it up without a namespace would also find an attribute from any namespace
                if (localName.equals(getAttributeLocalName(i)) && StringUtils.isEmpty(getAttributeNamespace(i))) {
                    return getAttributeValue(i);
                }
            }
            return null;
        }
    }

    /**
     * Has the message of the first schema error, and all errors as failure details.
     */
    protected static class SchemaViolationException extends SAXException {

        private static final long serialVersionUID = 1L;

        protected final List<FlowableFailureDetail> failureDetails;

        protected SchemaViolationException(SAXParseException firstError, List<FlowableFailureDetail> failureDetails) {
            super(firstError.getMessage(), firstError);
            this.failureDetails = failureDetails;
        }
    }
}

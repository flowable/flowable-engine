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

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.FlowableConflictException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableForbiddenException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.api.FlowableTaskAlreadyClaimedException;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Base class for ExceptionHandlerAdvice controllers From http://spring.io/blog/2013/11/01/exception-handling-in-spring-mvc
 * 
 * @author Tijs Rademakers
 */
@ControllerAdvice
public class BaseExceptionHandlerAdvice {

    protected final Logger logger = LoggerFactory.getLogger(getClass());

    /**
     * Flag indicating whether to send the full error exception message for unknown exceptions.
     * If set to {@code true}, then the {@link Exception#getMessage()} will be set on the {@link ErrorInfo#setException(String)},
     * otherwise a unique error identifier will be set and a message containing that identifier will be logged.
     */
    protected boolean sendFullErrorException = true;

    @ResponseStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE) // 415
    @ExceptionHandler(FlowableContentNotSupportedException.class)
    @ResponseBody
    public ErrorInfo handleNotSupported(FlowableContentNotSupportedException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Content is not supported. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Content is not supported", e);
    }

    @ResponseStatus(HttpStatus.CONFLICT) // 409
    @ExceptionHandler(FlowableConflictException.class)
    @ResponseBody
    public ErrorInfo handleConflict(FlowableConflictException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Conflict. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Conflict", e);
    }

    @ResponseStatus(HttpStatus.CONFLICT) // 409
    @ExceptionHandler(FlowableOptimisticLockingException.class)
    @ResponseBody
    public ErrorInfo handleOptimisticLocking(FlowableOptimisticLockingException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Concurrent modification. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        ErrorInfo errorInfo = createErrorInfo("Conflict", e);
        // The exception message contains the entity, which can be a variable with its value
        errorInfo.setException("The entity was updated by another transaction concurrently");
        return errorInfo;
    }

    @ResponseStatus(HttpStatus.NOT_FOUND) // 404
    @ExceptionHandler(FlowableObjectNotFoundException.class)
    @ResponseBody
    public ErrorInfo handleNotFound(FlowableObjectNotFoundException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Not found. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Not found", e);
    }

    @ResponseStatus(HttpStatus.FORBIDDEN) // 403
    @ExceptionHandler(FlowableForbiddenException.class)
    @ResponseBody
    public ErrorInfo handleForbidden(FlowableForbiddenException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Forbidden. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Forbidden", e);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST) // 400
    @ExceptionHandler(FlowableIllegalArgumentException.class)
    @ResponseBody
    public ErrorInfo handleIllegalArgument(FlowableIllegalArgumentException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Illegal argument. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Bad request", e);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST) // 400
    @ExceptionHandler(FlowableIllegalStateException.class)
    @ResponseBody
    public ErrorInfo handleIllegalState(FlowableIllegalStateException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Illegal state. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Bad request", e);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST) // 400
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseBody
    public ErrorInfo handleBadMessageConversion(HttpMessageNotReadableException e, HttpServletRequest request) {
        if (sendFullErrorException) {
            if (logger.isDebugEnabled()) {
                logger.debug("Invalid message conversion. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
            }
            return new ErrorInfo("Bad request", e);
        } else {
            String errorIdentifier = UUID.randomUUID().toString();
            logger.warn("Invalid Message conversion exception. Error ID: {}. Message: {}, Request: {} {}", errorIdentifier, e.getMessage(), request.getMethod(), request.getRequestURI());
            ErrorInfo errorInfo = new ErrorInfo("Bad request", null);
            errorInfo.setException("Invalid HTTP message. Error ID: " + errorIdentifier);
            return errorInfo;
        }
    }

    @ResponseStatus(HttpStatus.CONFLICT) // 409
    @ExceptionHandler(FlowableTaskAlreadyClaimedException.class)
    @ResponseBody
    public ErrorInfo handleTaskAlreadyClaimed(FlowableTaskAlreadyClaimedException e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Task was already claimed. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        return createErrorInfo("Task was already claimed", e);
    }

    @ResponseStatus(HttpStatus.BAD_REQUEST) // 400
    @ExceptionHandler(BusinessError.class)
    @ResponseBody
    public ErrorInfo handleBusinessError(BusinessError e, HttpServletRequest request) {
        if (logger.isDebugEnabled()) {
            logger.debug("Business error. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        ErrorInfo errorInfo = createErrorInfo("Business error", e);

        for (BusinessError businessError : findBusinessErrors(e)) {
            errorInfo.setErrorCode(businessError.getErrorCode());
            if (StringUtils.isNotEmpty(businessError.getLocalizedMessage())) {
                errorInfo.setException(businessError.getLocalizedMessage());
            }
        }
        return errorInfo;
    }

    @ExceptionHandler(TypeMismatchException.class)
    public ResponseEntity<ErrorInfo> handleTypeMismatch(TypeMismatchException e, HttpServletRequest request) {
        if (e instanceof ConversionNotSupportedException) {
            // There is no converter for the type of the parameter, the client cannot do anything about it
            return handleOtherException(e, request);
        }
        if (logger.isDebugEnabled()) {
            logger.debug("Type mismatch. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
        }
        // The exception message contains Java types
        ErrorInfo errorInfo = new ErrorInfo("Bad request", null);
        errorInfo.setException(e.getPropertyName() != null ? "Invalid value for parameter '" + e.getPropertyName() + "'" : "Invalid parameter value");
        return ResponseEntity.badRequest().body(errorInfo);
    }

    // Fall back

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorInfo> handleOtherException(Exception e, HttpServletRequest request) {
        ResponseEntity.BodyBuilder responseBuilder;
        String message;
        if (e instanceof ErrorResponse errorResponse) {
            // Spring MVC exceptions (e.g. no handler found, method not supported) define their own status
            HttpStatusCode status = errorResponse.getStatusCode();
            responseBuilder = ResponseEntity.status(status).headers(errorResponse.getHeaders());
            message = errorResponse.getBody().getTitle();
            if (status.is4xxClientError()) {
                if (logger.isDebugEnabled()) {
                    logger.debug("Spring MVC client error. Message: {}, Request: {} {}", e.getMessage(), request.getMethod(), request.getRequestURI());
                }
                // The problem detail is meant for clients, the exception message can contain internal details (e.g. controller method signatures)
                ErrorInfo errorInfo = new ErrorInfo(message, null);
                if (e instanceof NoHandlerFoundException || e instanceof NoResourceFoundException) {
                    // Without a code, a client cannot tell a wrong URL from an entity that does not exist
                    errorInfo.setFailureCode(FlowableFailureCodes.ENDPOINT_NOT_FOUND);
                    errorInfo.setException("No endpoint " + request.getMethod() + " " + request.getRequestURI() + ".");
                } else {
                    errorInfo.setException(errorResponse.getBody().getDetail());
                }
                return responseBuilder.body(errorInfo);
            }
        } else {
            responseBuilder = ResponseEntity.internalServerError();
            message = "Internal server error";
        }

        if (sendFullErrorException) {
            logger.error("Unhandled exception. Request: {} {}", request.getMethod(), request.getRequestURI(), e);
            return responseBuilder.body(new ErrorInfo(message, e));
        } else {

            String errorIdentifier = UUID.randomUUID().toString();
            logger.error("Unhandled exception. Error ID: {}. Request: {} {}", errorIdentifier, request.getMethod(), request.getRequestURI(), e);
            ErrorInfo errorInfo = new ErrorInfo(message, e);
            errorInfo.setException("Error with ID: " + errorIdentifier);
            return responseBuilder.body(errorInfo);
        }
    }

    protected ErrorInfo createErrorInfo(String message, FlowableException e) {
        ErrorInfo errorInfo = new ErrorInfo(message, e);
        errorInfo.setFailureCode(e.getFailureCode());
        if (!e.getFailureDetails().isEmpty()) {
            errorInfo.setFailureDetails(e.getFailureDetails().stream().map(FailureDetailResponse::new).toList());
        }
        if (FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED.equals(e.getFailureCode())) {
            // The engines wrap a business error which must not be caught, e.g. the one of a sequence flow condition expression.
            // For a client it is the same as a business error that is not wrapped.
            for (BusinessError businessError : findBusinessErrors(e)) {
                errorInfo.setMessage("Business error");
                errorInfo.setErrorCode(businessError.getErrorCode());
            }
        }
        return errorInfo;
    }

    /**
     * The business errors in the cause chain, starting with the outermost one.
     * The innermost business error is the original one, the outer ones only describe why it was not handled.
     */
    protected List<BusinessError> findBusinessErrors(Throwable e) {
        List<BusinessError> businessErrors = new ArrayList<>();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = e; cause != null && visited.add(cause); cause = cause.getCause()) {
            if (cause instanceof BusinessError businessError) {
                businessErrors.add(businessError);
            }
        }
        return businessErrors;
    }

    public boolean isSendFullErrorException() {
        return sendFullErrorException;
    }

    public void setSendFullErrorException(boolean sendFullErrorException) {
        this.sendFullErrorException = sendFullErrorException;
    }
}

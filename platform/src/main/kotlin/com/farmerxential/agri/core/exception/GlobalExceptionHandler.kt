package com.farmerxential.agri.core.exception

import com.farmerxential.agri.core.dto.ApiResponse
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.bind.support.WebExchangeBindException
import org.springframework.web.server.ResponseStatusException

class TenantNotFoundException(message: String) : RuntimeException(message)
class FarmerNotFoundException(message: String) : RuntimeException(message)
class InvalidCredentialsException(message: String) : RuntimeException(message)
class MlServiceUnavailableException(message: String) : RuntimeException(message)

@RestControllerAdvice
class GlobalExceptionHandler {
    private val logger = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)

    @ExceptionHandler(TenantNotFoundException::class)
    fun handleTenantNotFound(ex: TenantNotFoundException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ApiResponse(success = false, message = ex.message ?: "Tenant not found"))
    }

    @ExceptionHandler(FarmerNotFoundException::class)
    fun handleFarmerNotFound(ex: FarmerNotFoundException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ApiResponse(success = false, message = ex.message ?: "Farmer profile not found"))
    }

    @ExceptionHandler(InvalidCredentialsException::class)
    fun handleInvalidCredentials(ex: InvalidCredentialsException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(ApiResponse(success = false, message = ex.message ?: "Invalid authentication credentials"))
    }

    @ExceptionHandler(MlServiceUnavailableException::class)
    fun handleMlUnavailable(ex: MlServiceUnavailableException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(ApiResponse(success = false, message = ex.message ?: "ML Prediction service unavailable"))
    }

    // Thrown by @PreAuthorize (isAuthenticated()/hasRole()/hasAnyRole()) on denial — whether the
    // request carried no token at all or a valid one lacking the required role. Without this
    // handler it fell through to handleGeneralException as a bare 500, hiding a routine
    // authorization failure behind "Internal system error".
    @ExceptionHandler(AccessDeniedException::class)
    fun handleAccessDenied(ex: AccessDeniedException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
            .body(ApiResponse(success = false, message = "Access denied: insufficient privileges"))
    }

    @ExceptionHandler(AuthenticationException::class)
    fun handleAuthenticationException(ex: AuthenticationException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .body(ApiResponse(success = false, message = "Not authenticated"))
    }

    // Thrown when a @Valid @RequestBody DTO fails its Jakarta Bean Validation constraints.
    // WebExchangeBindException extends ResponseStatusException, so without this dedicated handler
    // it would still get a 400 from handleResponseStatusException below — but only a generic
    // "Validation failed" message, not per-field detail. Spring picks the more specific handler
    // (this one) over the supertype handler automatically.
    @ExceptionHandler(WebExchangeBindException::class)
    fun handleValidationException(ex: WebExchangeBindException): ResponseEntity<ApiResponse<Map<String, String?>>> {
        val fieldErrors = ex.bindingResult.fieldErrors.associate { it.field to it.defaultMessage }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse(success = false, message = "Validation failed", data = fieldErrors))
    }

    @ExceptionHandler(ResponseStatusException::class)
    fun handleResponseStatusException(ex: ResponseStatusException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(ex.statusCode)
            .body(ApiResponse(success = false, message = ex.reason ?: ex.message ?: "Request rejected"))
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleIllegalArgument(ex: IllegalArgumentException): ResponseEntity<ApiResponse<Nothing>> {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ApiResponse(success = false, message = ex.message ?: "Invalid argument provided"))
    }

    // DB constraint failures (duplicate key, FK violation, ...) previously fell through to the
    // generic 500 "Internal system error", which told the caller nothing. Map them to a clear 409
    // instead — a real, actionable message — while keeping the raw SQL/constraint detail server-side
    // only (logged, never returned) so nothing sensitive leaks.
    @ExceptionHandler(DataIntegrityViolationException::class)
    fun handleDataIntegrity(ex: DataIntegrityViolationException): ResponseEntity<ApiResponse<Nothing>> {
        logger.warn("Data integrity violation: {}", ex.message)
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(ApiResponse(success = false, message = "This action conflicts with existing data — it may already exist or reference something that doesn't."))
    }

    // ex.message used to be interpolated straight into the client-facing response body — an
    // information-disclosure gap (stack trace detail, SQL fragments, internal class names, etc.
    // leaking to callers). Full detail still goes to the server log; the client only ever gets a
    // fixed, generic message.
    @ExceptionHandler(Exception::class)
    fun handleGeneralException(ex: Exception): ResponseEntity<ApiResponse<Nothing>> {
        logger.error("Unhandled exception", ex)
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ApiResponse(success = false, message = "Internal system error — please try again or contact support"))
    }
}

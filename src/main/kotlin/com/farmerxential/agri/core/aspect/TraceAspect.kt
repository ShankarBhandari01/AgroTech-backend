package com.farmerxential.agri.core.aspect

import org.aspectj.lang.ProceedingJoinPoint
import org.aspectj.lang.annotation.Around
import org.aspectj.lang.annotation.Aspect
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Trace(val description: String = "")

@Aspect
@Component
class TraceAspect {
    private val logger = LoggerFactory.getLogger(TraceAspect::class.java)

    @Around("@annotation(trace)")
    fun traceExecution(joinPoint: ProceedingJoinPoint, trace: Trace): Any? {
        val methodName = joinPoint.signature.toShortString()
        val desc = if (trace.description.isNotBlank()) " (${trace.description})" else ""
        val startTime = System.currentTimeMillis()

        logger.info("[TELEMETRY TRACE START] Entering $methodName$desc")

        return try {
            val result = joinPoint.proceed()
            val executionTime = System.currentTimeMillis() - startTime
            logger.info("[TELEMETRY TRACE END] Exited $methodName in ${executionTime}ms")
            result
        } catch (ex: Exception) {
            val executionTime = System.currentTimeMillis() - startTime
            logger.error("[TELEMETRY TRACE ERROR] $methodName failed after ${executionTime}ms: ${ex.message}")
            throw ex
        }
    }
}

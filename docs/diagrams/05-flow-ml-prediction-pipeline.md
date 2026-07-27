# ML Prediction Pipeline

Source: `PredictionController.kt`, `PredictionService.kt`/`PredictionServiceImpl`,
`PredictionTaskProducer.kt`, `PredictionQueueConsumer.kt`, `FastApiMlClient.kt` — all read in full,
confirmed current (2026-07-26). Async, queue-based: the HTTP call only enqueues a job and returns a
`jobId`; a background coroutine loop calls the real FastAPI ML service and writes the result back.

## End-to-end sequence (any of the 4 enqueue entry points)

```mermaid
sequenceDiagram
    actor Caller as Client / RegisterUserUseCase
    participant PC as PredictionController
    participant PS as PredictionServiceImpl
    participant PG as Postgres (farmer_predictions)
    participant PTP as PredictionTaskProducer
    participant Redis as Redis (prediction_ml_queue)
    participant PQC as PredictionQueueConsumer
    participant WS as WebSocket handler
    participant ML as FastApiMlClient
    participant FastAPI as External FastAPI ML service

    Caller->>PC: POST /ml/coldstart/predict<br/>POST /ml/farmers/{id}/predict<br/>GET /ml/crop-health<br/>(or internal call from registration)
    PC->>PS: enqueueXxxPrediction(...)
    PS->>PG: INSERT farmer_predictions {status: QUEUED, taskType, input}
    PS->>PTP: publishPredictionJob(jobId, tenantId, taskType, payload)
    PTP->>Redis: enqueueJob(QueueTaskJob)
    PS-->>PC: jobId
    PC-->>Caller: 201/202 {data: {jobId}}

    Note over PQC: background coroutine loop, started on ApplicationReadyEvent<br/>polls with 5s timeout, forever

    PQC->>Redis: pollJob(timeoutSeconds=5)
    Redis-->>PQC: QueueTaskJob
    PQC->>PG: findById(jobId) — load the row created above
    PQC->>PG: UPDATE status=RUNNING
    PQC->>PQC: publish PredictionStartedEvent

    PQC->>ML: callMlService(job) — see branching below
    ML->>FastAPI: HTTP call (resilience4j-wrapped: CircuitBreaker + Retry + Bulkhead + TimeLimiter)
    alt FastAPI responds OK
        FastAPI-->>ML: PythonMlResponse
    else FastAPI down / circuit open / timeout
        ML->>ML: run named fallback method directly (not via annotation reflection)
        ML-->>PQC: fallback PythonMlResponse {status: FALLBACK, ...}
    end
    ML-->>PQC: PythonMlResponse

    PQC->>PG: UPDATE status=COMPLETED, result=json, confidence, executionTimeMs
    PQC->>PQC: publish PredictionCompletedEvent
    PQC->>WS: broadcastStatus(COMPLETED, result)

    Note over PQC,PG: on any exception during callMlService,<br/>UPDATE status=FAILED, errorMessage — PredictionFailedEvent + WS broadcast instead

    Caller->>PC: GET /ml/predict_status/{jobId} (poll)
    PC->>PS: getPredictionStatus(jobId)
    PS->>PG: findById(jobId)
    PS-->>PC: PredictionStatusResponse{status, result, errorMessage}
    PC-->>Caller: 200 {data}
```

## Enqueue entry points → `MLTaskType`

```mermaid
flowchart LR
    A["POST /ml/coldstart/predict"] --> T1["MLTaskType.COLDSTART_COORDINATES<br/>entityType=COORDINATE"]
    B["POST /ml/farmers/{id}/predict"] --> T2["MLTaskType.FARMER_RISK<br/>entityType=FARMER"]
    C["RegisterUserUseCase auto-fire<br/>after FARMER profile created"] --> T3["MLTaskType.FARMER_CROP_VULNERABILITY<br/>entityType=FARMER"]
    D["GET /ml/crop-health"] --> T4["MLTaskType.CROP_HEALTH<br/>entityType=SYSTEM, entityId=&quot;system-crop-health&quot;<br/>(system-wide, no real farmer)"]

    T1 --> Q[("farmer_predictions row<br/>+ Redis queue job")]
    T2 --> Q
    T3 --> Q
    T4 --> Q
```

## `PredictionQueueConsumer.callMlService()` branching (the actual `when`)

```mermaid
flowchart TD
    Job["QueueTaskJob.taskType"] --> Switch{"when (taskType)"}
    Switch -->|"CROP_HEALTH"| CH["mlClient.getCropHealth()<br/>GET /predict/crop-health, no body"]
    Switch -->|"FARMER_RISK or<br/>FARMER_CROP_VULNERABILITY"| FR["parse payload → FarmerInputPayload<br/>mlClient.predictFarmer(...)<br/>POST /predict/farmer"]
    Switch -->|"else (COLDSTART_COORDINATES<br/>and any other/unknown type)"| CS["parse payload → ColdstartInputPayload<br/>mlClient.predictColdstart(...)<br/>POST /predict/coldstart"]

    style CH fill:#1f3a5a,color:#fff
    style FR fill:#1f3a5a,color:#fff
    style CS fill:#3a3a1f,color:#fff
```

> The `else` branch is a genuine catch-all, not just the coldstart case — historically this was a
> bug (the whole method used to unconditionally call `predictColdstart` regardless of `taskType`,
> silently mishandling every farmer-linked job). Confirmed current code correctly discriminates
> `CROP_HEALTH` and `FARMER_RISK`/`FARMER_CROP_VULNERABILITY` before falling through.

## Resilience wrapping on `FastApiMlClient`

```mermaid
flowchart TD
    Call["predictFarmer / predictColdstart / getHealth / getCropHealth"] --> CB["@CircuitBreaker(name=fastapi-ml)"]
    CB --> Retry["@Retry(name=fastapi-ml)<br/>(predictFarmer only)"]
    Retry --> BH["@Bulkhead(name=fastapi-ml)"]
    BH --> TL["timeLimiterRegistry.timeLimiter(fastapi-ml)<br/>.executeSuspendFunction { ... }"]
    TL --> HTTP["WebClient call to FastAPI"]
    HTTP -->|"success"| Result["PythonMlResponse"]
    HTTP -->|"exception"| Catch["catch block calls the named<br/>fallback method DIRECTLY"]
    Catch --> FB1["predictFallback: risk_score=45.0,<br/>disease_type=&quot;Early Leaf Moisture Stress (Fallback)&quot;"]
    Catch --> FB2["predictColdstartFallback: ndvi=0.75,<br/>yield_forecast=&quot;4.2 MT/Ha&quot;"]
    Catch --> FB3["cropHealthFallback: status=FALLBACK,<br/>top_risk_factors=[Crop Health Service Unavailable]"]
    Catch --> FB4["healthFallback: status=unavailable<br/>(this one still uses annotation fallbackMethod=,<br/>since getHealth takes no farmer/coordinate args)"]
```

`@TimeLimiter`'s own annotation form is **not used** — it only supports
`CompletionStage`/`Future`-returning methods, and Kotlin `suspend fun` compiles to a
`Continuation`-appended signature the aspect can't recognize (this failed at runtime, not compile
time, before the fix: `"has unsupported by @TimeLimiter return type"`). The programmatic
`executeSuspendFunction` call gets the identical configured timeout per retry attempt instead.
Similarly, `predictFarmer`/`predictColdstart`/`getCropHealth` call their fallback directly from the
`catch` block rather than via `fallbackMethod=` — resilience4j-spring6's reflection-based fallback
resolution can only match a bare `(ex: Throwable)` shape against a suspend function's compiled
signature, so any fallback needing the original call's own arguments is structurally unreachable
through the annotation.

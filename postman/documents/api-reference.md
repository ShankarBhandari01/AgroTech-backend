this # 🌾 AgriTech SaaS API Reference

> **Platform:** AgriTech SaaS — A multi-tenant agricultural management platform supporting farmers, extension workers, crop monitoring, field tracking, machine learning predictions, and administrative oversight.

---

## 📋 Table of Contents

1. [Getting Started](#getting-started)
2. [Authentication 🔐](#1-authentication-)
3. [Admin Session Management 🖥️](#2-admin-session-management-)
4. [Audit Logs 📝](#3-audit-logs-)
5. [Admin Audit Logs 🔍](#4-admin-audit-logs-)
6. [Alerts ⚠️](#5-alerts-)
7. [Crops 🌱](#6-crops-)
8. [Dashboard & Analytics 📊](#7-dashboard--analytics-)
9. [Field Tracking — Admin 🗺️](#8-field-tracking--admin-)
10. [Field Tracking — Worker 📍](#9-field-tracking--worker-)
11. [GIS / Sentinel 🛰️](#10-gis--sentinel-)
12. [Interventions 🩺](#11-interventions-)
13. [Animal Types / Livestock 🐄](#12-animal-types--livestock-)
14. [Machine Learning 🤖](#13-machine-learning-)
15. [Media / Files 📁](#14-media--files-)
16. [Notifications 🔔](#15-notifications-)
17. [Regions 🗾](#16-regions-)
18. [Roles & Permissions 🔑](#17-roles--permissions-)
19. [Specialties 🎓](#18-specialties-)
20. [System Health 💚](#19-system-health-)
21. [Tenants — Admin 🏢](#20-tenants--admin-)
23. [Users 👤](#22-users-)
24. [Registration Drafts 📄](#23-registration-drafts-)
25. [Farmers 🧑‍🌾](#24-farmers-)
26. [Production Units / Farms 🏡](#25-production-units--farms-)
27. [Extension Workers / Agents 👷](#26-extension-workers--agents-)
28. [Weather 🌤️](#27-weather-)
29. [Variables](#variables)

---

## Getting Started

### Base URL

All API requests are made relative to the base URL. In Postman, this is stored as a collection variable:

```
{{baseUrl}}
```

**Example:** `https://api.agritech.example.com/api/v1`

---

### Authentication

The API uses **JWT Bearer Token** authentication. Include the token in the `Authorization` header for all protected endpoints:

```
Authorization: Bearer {{jwt_token}}
```

Obtain a token by calling [`POST /auth/login`](#1-authentication-). The token is short-lived; use [`POST /auth/refresh`](#1-authentication-) to obtain a new access token without re-authenticating.

---

### Tenant Context

This is a **multi-tenant** platform. Most endpoints require the caller's tenant to be identified via the custom header:

```
X-Tenant-ID: <your-tenant-id>
```

Alternatively, tenant context may be resolved from the authenticated user's JWT claims automatically.

---

### Common Response Codes

| Status | Meaning |
|--------|---------|
| `200 OK` | Request succeeded |
| `201 Created` | Resource created successfully |
| `204 No Content` | Request succeeded, no body returned |
| `400 Bad Request` | Invalid request payload or parameters |
| `401 Unauthorized` | Missing or invalid JWT token |
| `403 Forbidden` | Authenticated but insufficient permissions |
| `404 Not Found` | Resource does not exist |
| `409 Conflict` | Duplicate resource or state conflict |
| `422 Unprocessable Entity` | Validation error |
| `500 Internal Server Error` | Unexpected server error |

---

## 1. Authentication 🔐

**Base path:** `/auth`

Handles user identity, session lifecycle, and token management.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/auth/me` | Get current authenticated user profile | ✅ |
| `POST` | `/auth/login` | User login — returns JWT access & refresh tokens | ❌ |
| `POST` | `/auth/refresh` | Refresh JWT access token using a refresh token | ✅ |
| `POST` | `/auth/tenant-signup` | Register an organisation (created in `PENDING` state awaiting approval) | ❌ |
| `POST` | `/auth/activate` | Redeem an activation or password-reset link and set a new password | ❌ |
| `POST` | `/auth/logout` | Logout user and revoke the current active session | ✅ |
| `GET` | `/auth/sessions` | List all active device sessions for the current user | ✅ |
| `DELETE` | `/auth/sessions/{id}` | Revoke a specific device session by ID | ✅ |
| `DELETE` | `/auth/sessions` | Revoke all other device sessions except the current one | ✅ |

> **Note:** `POST /auth/login` and `POST /auth/tenant-signup` are public endpoints and do not require a Bearer token.

---

## 2. Admin Session Management 🖥️

**Base path:** `/admin-dashboard`

Allows administrators to inspect and manage active sessions across the tenant.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/sessions` | Get all active sessions within the caller's tenant | ✅ |
| `DELETE` | `/admin-dashboard/sessions/{userId}` | Revoke every session for a specific user (force-logout) | ✅ |
| `GET` | `/admin-dashboard/online` | Get a list of currently online user IDs in the tenant | ✅ |
| `GET` | `/admin-dashboard/online/users` | Get online users with full identity and device details | ✅ |

---

## 3. Audit Logs 📝

**Base path:** `/audit-logs`

Tenant-scoped audit trail for tracking actions performed within the platform.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/audit-logs` | Retrieve audit logs for the current tenant | ✅ |
| `POST` | `/audit-logs` | Record a new audit log entry | ✅ |

---

## 4. Admin Audit Logs 🔍

**Base path:** `/admin-dashboard`

System-wide audit log access for platform administrators.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/audit-logs` | Get paginated system-wide audit logs | ✅ |
| `GET` | `/admin-dashboard/users/{userId}/activity` | Get activity log timeline for a specific user | ✅ |

**Query Parameters — `GET /admin-dashboard/audit-logs`:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `page` | `integer` | Page number (default: `1`) |
| `limit` | `integer` | Results per page (default: `20`) |
| `userId` | `string` | Filter by user ID |
| `actionType` | `string` | Filter by action type |
| `entityType` | `string` | Filter by entity type |

**Query Parameters — `GET /admin-dashboard/users/{userId}/activity`:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `limit` | `integer` | Maximum number of activity entries to return |

---

## 5. Alerts ⚠️

**Base path:** `/alerts`

Early warning alert management for crop and field conditions.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/alerts` | Get all active alerts for the current tenant | ✅ |
| `GET` | `/alerts/{id}` | Get a specific alert by ID | ✅ |
| `POST` | `/alerts` | Create a new early warning alert | ✅ |
| `PATCH` | `/alerts/{id}/status` | Update the status of an alert | ✅ |
| `DELETE` | `/alerts/{id}` | Delete an alert | ✅ |

---

## 6. Crops 🌱

**Base path:** `/admin-dashboard/crops`

Manage the platform's reference crop catalogue.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/crops` | Get the full list of supported crop types | ✅ |
| `GET` | `/admin-dashboard/crops/paged` | Get a paginated page of the crop catalogue | ✅ |
| `POST` | `/admin-dashboard/crops` | Add a new crop to the reference list | ✅ |
| `PATCH` | `/admin-dashboard/crops/{id}` | Rename / update a crop | ✅ |
| `DELETE` | `/admin-dashboard/crops/{id}` | Delete a crop from the catalogue | ✅ |

**Query Parameters — `GET /admin-dashboard/crops/paged`:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `search` | `string` | Search term to filter crops by name |
| `page` | `integer` | Page number |
| `limit` | `integer` | Results per page |

---

## 7. Dashboard & Analytics 📊

**Base path:** `/admin-dashboard`

Aggregated metrics, reports, and intervention logs for the admin dashboard.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/overview` | Get aggregated admin dashboard overview | ✅ |
| `GET` | `/admin-dashboard/stats` | Get high-level dashboard statistics | ✅ |
| `GET` | `/admin-dashboard/active-alerts` | Get active early-warning alerts for the dashboard | ✅ |
| `GET` | `/admin-dashboard/crop-health` | Get crop health metrics | ✅ |
| `GET` | `/admin-dashboard/interventions` | Get recent intervention logs | ✅ |
| `POST` | `/admin-dashboard/interventions` | Create a new intervention log | ✅ |
| `GET` | `/admin-dashboard/weather-today` | Get today's weather summary | ✅ |
| `GET` | `/admin-dashboard/reports/summary` | Get report summary statistics | ✅ |
| `GET` | `/admin-dashboard/reports/interventions` | Get intervention report logs | ✅ |
| `GET` | `/admin-dashboard/reports/extension-workers` | Get extension worker performance report | ✅ |
| `POST` | `/admin-dashboard/reports/export` | Export an analytics report as PDF or CSV | ✅ |

---

## 8. Field Tracking — Admin 🗺️

**Base path:** `/admin-dashboard/field`

Real-time and historical field worker location data for administrators.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/field/live` | Get live positions of all workers in the tenant | ✅ |
| `GET` | `/admin-dashboard/field/shifts` | List worker shifts (paginated) | ✅ |
| `GET` | `/admin-dashboard/field/workers/{userId}/trail` | Get the GPS trail for a specific worker | ✅ |

**Query Parameters — `GET /admin-dashboard/field/shifts`:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `page` | `integer` | Page number |
| `limit` | `integer` | Results per page |

---

## 9. Field Tracking — Worker 📍

**Base path:** `/field`

Worker-facing endpoints for shift management and GPS location reporting.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `POST` | `/field/shifts/start` | Start a new work shift | ✅ |
| `POST` | `/field/shifts/stop` | Stop the current active work shift | ✅ |
| `GET` | `/field/shifts/current` | Get the current active shift | ✅ |
| `POST` | `/field/locations` | Report a batch of GPS location fixes | ✅ |
| `GET` | `/field/me/trail` | Get the authenticated worker's own GPS trail | ✅ |

---

## 10. GIS / Sentinel 🛰️

**Base path:** `/gis/sentinel`

Satellite imagery tiles from the Sentinel programme for geospatial visualisation.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/gis/sentinel/tiles/{z}/{x}/{y}.png` | Fetch a Sentinel satellite tile image (returns PNG) | ✅ |

**Path Parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `z` | `integer` | Zoom level |
| `x` | `integer` | Tile X coordinate |
| `y` | `integer` | Tile Y coordinate |

---

## 11. Interventions 🩺

**Base path:** `/interventions`

Manage agronomic interventions — actions taken to address crop or field issues.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/interventions` | List all interventions | ✅ |
| `GET` | `/interventions/{id}` | Get a specific intervention by ID | ✅ |
| `POST` | `/interventions` | Create a new intervention | ✅ |
| `PATCH` | `/interventions/{id}` | Update an intervention | ✅ |
| `PATCH` | `/interventions/{id}/status` | Change the status of an intervention | ✅ |
| `PATCH` | `/interventions/{id}/assign` | Assign an intervention to a worker | ✅ |

---

## 12. Animal Types / Livestock 🐄

**Base path:** `/admin-dashboard/animal-types`

Manage the reference list of animal/livestock types used across the platform.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/animal-types` | Get the full list of animal types | ✅ |
| `GET` | `/admin-dashboard/animal-types/paged` | Get a paginated list of animal types | ✅ |
| `POST` | `/admin-dashboard/animal-types` | Add a new animal type | ✅ |
| `PATCH` | `/admin-dashboard/animal-types/{id}` | Update an existing animal type | ✅ |
| `DELETE` | `/admin-dashboard/animal-types/{id}` | Delete an animal type | ✅ |

**Query Parameters — `GET /admin-dashboard/animal-types/paged`:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `search` | `string` | Search term to filter by name |
| `page` | `integer` | Page number |
| `limit` | `integer` | Results per page |

---

## 13. Machine Learning 🤖

**Base path:** `/ml`

AI/ML-powered crop prediction and health assessment services.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/ml/health` | ML service health check | ❌ |
| `POST` | `/ml/coldstart/predict` | Cold-start crop prediction (no farmer history required) | ✅ |
| `POST` | `/ml/farmers/{farmerId}/predict` | Run a crop prediction for a specific farmer | ✅ |
| `GET` | `/ml/crop-health` | Get crop health predictions | ✅ |
| `GET` | `/ml/predict_status/{jobId}` | Get the status of a prediction job | ✅ |
| `GET` | `/ml/predictions/status/{jobId}` | Alias — get prediction job status | ✅ |
| `GET` | `/ml/predictions` | List all predictions | ✅ |
| `GET` | `/ml/farmers/{farmerId}/predictions` | Get all predictions for a specific farmer | ✅ |

> **Note:** Prediction jobs are asynchronous. Submit a prediction request and poll `GET /ml/predict_status/{jobId}` until the job reaches a terminal state (`COMPLETED` or `FAILED`).

---

## 14. Media / Files 📁

**Base path:** `/files`

File upload and retrieval for documents, images, and other media.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `POST` | `/files` | Upload a file (`multipart/form-data`) | ✅ |
| `GET` | `/files/documents/{userId}` | List all documents uploaded for a user | ✅ |
| `GET` | `/files/{key}` | Serve / download a file by its storage key | ✅ |

> **Note:** `POST /files` expects a `multipart/form-data` request body with the file attached as the `file` field.

---

## 15. Notifications 🔔

**Base path:** `/notifications`

In-app notification management for the authenticated user.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/notifications` | List all notifications for the current user | ✅ |
| `GET` | `/notifications/unread-count` | Get the count of unread notifications | ✅ |
| `PATCH` | `/notifications/{id}/read` | Mark a specific notification as read | ✅ |
| `PATCH` | `/notifications/read-all` | Mark all notifications as read | ✅ |
| `DELETE` | `/notifications/{id}` | Delete a notification | ✅ |

---

## 16. Regions 🗾

**Base path:** `/admin-dashboard/regions`

Manage geographic regions used for farmer and worker assignment.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/regions` | List all regions | ✅ |
| `POST` | `/admin-dashboard/regions` | Create a new region | ✅ |
| `PATCH` | `/admin-dashboard/regions/{id}` | Update a region | ✅ |
| `DELETE` | `/admin-dashboard/regions/{id}` | Delete a region | ✅ |

---

## 17. Roles & Permissions 🔑

**Base path:** `/admin-dashboard`

Role-based access control (RBAC) — manage roles, permissions, and modules.

### Roles

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/roles` | List all roles | ✅ |
| `POST` | `/admin-dashboard/roles` | Create a new role | ✅ |
| `GET` | `/admin-dashboard/roles/{id}` | Get a role by ID | ✅ |
| `GET` | `/admin-dashboard/roles/{id}/permissions` | Get all permissions assigned to a role | ✅ |
| `POST` | `/admin-dashboard/roles/{id}/permissions` | Assign permissions to a role | ✅ |
| `DELETE` | `/admin-dashboard/roles/{id}/permissions/{permissionId}` | Revoke a specific permission from a role | ✅ |

### Permissions

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/permissions` | List all permissions | ✅ |
| `POST` | `/admin-dashboard/permissions` | Create a new permission | ✅ |

### Modules

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/modules` | List all modules | ✅ |
| `POST` | `/admin-dashboard/modules` | Create a new module | ✅ |

---

## 18. Specialties 🎓

**Base path:** `/admin-dashboard/specialties`

Manage specialties that can be assigned to extension workers.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/specialties` | List all specialties | ✅ |
| `POST` | `/admin-dashboard/specialties` | Create a new specialty | ✅ |
| `PATCH` | `/admin-dashboard/specialties/{id}` | Update a specialty | ✅ |
| `DELETE` | `/admin-dashboard/specialties/{id}` | Delete a specialty | ✅ |

---

## 19. System Health 💚

**Base path:** `/health`, `/actuator`

Application and infrastructure health monitoring endpoints.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/health` | Application-level health check | ❌ |
| `GET` | `/actuator/health` | Spring Boot Actuator health endpoint | ❌ |
| `GET` | `/actuator/info` | Spring Boot Actuator application info | ❌ |
| `GET` | `/actuator/metrics` | Spring Boot Actuator metrics | ❌ |

> **Note:** Actuator endpoints may be secured in production environments. Consult your deployment configuration.

---

## 20. Tenants — Admin 🏢

**Base path:** `/admin-dashboard`

Platform-level tenant management for super-administrators.

### Settings

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/settings` | Get current platform settings | ✅ |
| `PATCH` | `/admin-dashboard/settings` | Update platform settings | ✅ |
| `GET` | `/admin-dashboard/platform-settings` | Get estate-wide settings (platform owner only) | ✅ |
| `PATCH` | `/admin-dashboard/platform-settings` | Update estate-wide settings, e.g. the photo authenticity check | ✅ |

### Tenant CRUD

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/tenants` | List tenants, unpaged, for pickers and switchers | ✅ |
| `GET` | `/admin-dashboard/tenants-manage` | List tenants paged, with search and status/type filters | ✅ |
| `POST` | `/admin-dashboard/tenants-manage` | Create a tenant, ACTIVE immediately | ✅ |
| `GET` | `/admin-dashboard/tenants-manage/{id}` | Get a tenant by ID | ✅ |
| `PATCH` | `/admin-dashboard/tenants-manage/{id}` | Update a tenant's details | ✅ |
| `PATCH` | `/admin-dashboard/tenants-manage/{id}/status` | Update a tenant's status (e.g. activate, suspend) | ✅ |
| `DELETE` | `/admin-dashboard/tenants-manage/{id}` | Delete a tenant | ✅ |

> **Note:** `PLATFORM` is refused as a tenant type on both create and update — the platform tenant is installed out of band, and a second one would be a second estate owner.

---

## 22. Users 👤

**Base path:** `/admin-dashboard/users`

User account management within a tenant.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/admin-dashboard/users` | List all users in the tenant | ✅ |
| `POST` | `/admin-dashboard/users` | Create a new user | ✅ |
| `GET` | `/admin-dashboard/users/{id}` | Get a user by ID | ✅ |
| `PUT` | `/admin-dashboard/users/{id}` | Update a user (full replacement) | ✅ |
| `DELETE` | `/admin-dashboard/users/{id}` | Delete a user | ✅ |
| `PATCH` | `/admin-dashboard/users/{id}/status` | Update a user's status (e.g. activate, deactivate) | ✅ |

---

## 23. Registration Drafts 📄

**Base path:** `/registration-drafts`

Manage draft registrations before formal submission and review.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/registration-drafts` | List all registration drafts | ✅ |
| `POST` | `/registration-drafts` | Create a new registration draft | ✅ |
| `GET` | `/registration-drafts/{id}` | Get a draft by ID | ✅ |
| `PATCH` | `/registration-drafts/{id}` | Update a draft | ✅ |
| `DELETE` | `/registration-drafts/{id}` | Delete a draft | ✅ |
| `POST` | `/registration-drafts/{id}/submit` | Submit a draft for formal review | ✅ |

---

## 24. Farmers 🧑‍🌾

**Base path:** `/farmers`

Farmer profile management and ranked listings.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/farmers` | List all farmers | ✅ |
| `POST` | `/farmers` | Create a new farmer profile | ✅ |
| `GET` | `/farmers/{id}` | Get a farmer by ID | ✅ |
| `PUT` | `/farmers/{id}` | Update a farmer profile (full replacement) | ✅ |
| `DELETE` | `/farmers/{id}` | Delete a farmer | ✅ |
| `PATCH` | `/farmers/{id}/status` | Update a farmer's status | ✅ |
| `GET` | `/farmers/paginated` | List farmers with pagination | ✅ |
| `GET` | `/farmers/ranked` | List farmers ordered by ranking score | ✅ |

---

## 25. Production Units / Farms 🏡

**Base path:** `/production-units`

Manage farm / production unit records linked to farmers.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/production-units` | List all production units | ✅ |
| `POST` | `/production-units` | Create a new production unit | ✅ |
| `GET` | `/production-units/{id}` | Get a production unit by ID | ✅ |
| `PUT` | `/production-units/{id}` | Update a production unit (full replacement) | ✅ |
| `DELETE` | `/production-units/{id}` | Delete a production unit | ✅ |

---

## 26. Extension Workers / Agents 👷

**Base path:** `/extension-workers`

Manage extension worker (field agent) profiles.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/extension-workers` | List all extension workers | ✅ |
| `POST` | `/extension-workers` | Create a new extension worker | ✅ |
| `GET` | `/extension-workers/{id}` | Get an extension worker by ID | ✅ |
| `PUT` | `/extension-workers/{id}` | Update an extension worker (full replacement) | ✅ |
| `DELETE` | `/extension-workers/{id}` | Delete an extension worker | ✅ |

---

## 27. Weather 🌤️

**Base path:** `/weather`

Real-time weather and soil condition data.

| Method | Endpoint | Description | Auth Required |
|--------|----------|-------------|:-------------:|
| `GET` | `/weather/current` | Get current weather data for the tenant's location | ✅ |
| `GET` | `/weather/soil` | Get soil condition data | ✅ |

---

## Variables

The following Postman variables are used throughout this collection:

| Variable | Description | Example Value |
|----------|-------------|---------------|
| `{{baseUrl}}` | The base URL of the AgriTech API server | `https://api.agritech.example.com/api/v1` |
| `{{jwt_token}}` | JWT Bearer token obtained from `POST /auth/login` | `eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...` |
| `{{tenantId}}` | The tenant identifier sent in the `X-Tenant-ID` header | `tenant_abc123` |
| `{{refreshToken}}` | Refresh token used with `POST /auth/refresh` | `eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...` |

> **Tip:** Set `{{baseUrl}}` and `{{jwt_token}}` in your active Postman environment (e.g. **AgriTech - Local**) so all requests resolve correctly without manual edits.

---

*Generated for the AgriTech SaaS Kotlin Backend — covering **27 modules** and **130+ endpoints**.*

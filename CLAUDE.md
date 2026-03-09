# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build Commands

### Backend (Spring Boot 3 + Java 21)

```bash
cd backend

# Run development server
./gradlew bootRun          # Linux/Mac
gradlew.bat bootRun        # Windows

# Build production jar
./gradlew build

# Run tests
./gradlew test

# Run single test class
./gradlew test --tests com.pacs.system.SomeTestClass
```

**Ports**: API on `8080`, DICOM SCP on `11112`

### Frontend (React 18 + TypeScript + Vite)

```bash
cd frontend

# Install dependencies
npm install

# Run development server
npm run dev

# Build production
npm run build

# Lint
npm run lint
```

**Port**: `3000`

## Architecture Overview

This is a **PACS (Picture Archiving and Communication System)** medical imaging application with:

```
┌─────────────────────────────────────────────────────────┐
│  Frontend: React 18 + TypeScript + Ant Design 5         │
│  - Cornerstone.js for DICOM viewing                     │
│  - Zustand for state management                         │
└─────────────────────────────────────────────────────────┘
                          ↕ HTTP/REST
┌─────────────────────────────────────────────────────────┐
│  Backend: Spring Boot 3.4.3 + Java 21                   │
│  - Spring Data JPA | Spring Security | JWT              │
│  - dcm4che 5.31.0 for DICOM processing                  │
└─────────────────────────────────────────────────────────┘
                   ↕              ↕
           ┌──────────┐    ┌──────────┐
           │  MySQL   │    │  Redis   │
           └──────────┘    └──────────┘
```

### Backend Structure

```
backend/src/main/java/com/pacs/system/
├── PacsSystemApplication.java       # Entry point
├── config/                          # SecurityConfig, GlobalExceptionHandler
├── controller/                      # REST controllers (Auth, Patient, Study, Dicom)
├── service/                         # Business logic (AuthService, PatientService, StudyService)
├── repository/                      # JPA repositories
├── entity/                          # JPA entities (Patient, Study, Series, Instance, User)
├── dto/                             # DTOs and ApiResponse wrapper
├── security/                        # JWT auth (JwtTokenProvider, JwtAuthenticationFilter)
└── dicom/                           # DICOM handling (DicomService, DicomScpService)
```

### Core Domain Model

- **Patient** → has many **Study** → has many **Series** → has many **Instance**
- **User** → system users with roles (ADMIN/DOCTOR/TECHNICIAN/VIEWER)

### Key Technologies

| Layer | Technology |
|-------|------------|
| Backend | Java 21, Spring Boot 3.4.3, Spring Data JPA, Spring Security |
| DICOM | dcm4che 5.31.0 (core, image, imageio, net) |
| Auth | JWT (jjwt 0.12.5) |
| Database | MySQL 8.0+ (primary), PostgreSQL (optional) |
| Cache | Redis 6.0+ |
| Frontend | React 18, TypeScript, Vite 5, Ant Design 5 |
| DICOM Viewer | Cornerstone.js 2.6.1 |

## API Conventions

All responses use unified format:
```json
{
  "success": true,
  "code": "0",
  "message": "OK",
  "data": {},
  "traceId": "a1b2c3d4e5",
  "timestamp": 1736666666666
}
```

Error codes follow pattern: `SYS_XXX_XXXX` (system), `PAT_XXX_XXXX` (patient), `STD_XXX_XXXX` (study), `DCM_XXX_XXXX` (DICOM)

## Configuration

Key config in `backend/src/main/resources/application.yml`:
- Database: MySQL on `localhost:3306`, database `pacs_db`
- DICOM storage: `D:/dicom-storage` (configurable via `DICOM_STORAGE_PATH`)
- JWT secret: Must be changed in production

Default credentials: `admin` / `admin`

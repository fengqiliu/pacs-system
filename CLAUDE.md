# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build and Development Commands

### Backend (Spring Boot + Gradle)

```bash
cd backend

# Run development server (port 8080)
gradlew.bat bootRun

# Build production JAR
gradlew.bat build

# Run tests
gradlew.bat test

# Clean build artifacts
gradlew.bat clean
```

### Frontend (React + TypeScript + Vite)

```bash
cd frontend

# Install dependencies
npm install

# Run development server (port 3000)
npm run dev

# Build production bundle
npm run build

# Run linter
npm run lint
```

## Architecture Overview

This is a PACS (Picture Archiving and Communication System) for medical imaging with:

- **Backend**: Spring Boot 3.4.3, Java 21, Spring Data JPA, Spring Security, JWT, dcm4che 5.32.1 (DICOM)
- **Frontend**: React 18, TypeScript, Vite 5, Ant Design 5, Cornerstone.js (medical image viewing)
- **Database**: MySQL 8.0 (primary), Redis 6.0+ (cache)
- **DICOM**: C-STORE SCP on port 11112

### Layer Architecture

**Backend** (`backend/src/main/java/com/pacs/system/`):
- `controller/` - REST API endpoints (Auth, Patient, Study, Dicom)
- `service/` - Business logic
- `repository/` - JPA repositories (Patient, Study, Series, Instance, User)
- `entity/` - JPA entities
- `dto/` - Data transfer objects (DTOs, ApiResponse, error codes)
- `config/` - Configuration and exception handling
- `dicom/` - DICOM file handling (DcmService, DicomScpService, DicomMetadata)

**Frontend** (`frontend/src/`):
- `pages/` - Route components (Login, StudyList, StudyDetail, PatientList, ImageViewer, Report)
- `components/` - Shared components (Layout)
- `services/` - API client (axios-based with TypeScript types)
- `utils/` - Utilities including Cornerstone.js integration
- `styles/` - Global styles

### Data Model

```
Patient (1) ──< Study (1) ──< Series (1) ──< Instance
User (independent, for authentication)
```

## API Conventions

All API responses follow this format:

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

Error codes:
- `0` - Success
- `SYS_000_0001` - System error (500)
- `SYS_000_0002` - Invalid parameter (400)
- `SYS_000_0003` - Unauthorized (401)
- `SYS_000_0004` - Forbidden (403)
- `SYS_000_0005` - Not found (404)
- `PAT_002_*` - Patient-related errors
- `STD_003_*` - Study-related errors
- `SER_004_*` - Series-related errors
- `DCM_005_*` - DICOM-related errors

## Configuration

### Key Ports
- Backend API: **8080**
- Frontend dev server: **3000**
- DICOM SCP: **11112**

### Default Credentials
```
Username: admin
Password: admin
```

### Environment Variables
- `DB_PASSWORD` - Database password (default: root)
- `REDIS_PASSWORD` - Redis password
- `JWT_SECRET` - JWT signing key
- `DICOM_STORAGE_PATH` - DICOM file storage path (default: D:/dicom-storage)

## Documentation

- `README.md` - Project overview
- `QWEN.md` - Architecture and development standards
- `docs/API.md` - Complete API reference
- `docs/DATABASE.md` - Database schema details

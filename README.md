# Process Engine Adapter Camunda 7


[![stable](https://img.shields.io/badge/lifecycle-STABLE-green.svg)](https://github.com/holisticon#open-source-lifecycle)
[![Development branches](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/actions/workflows/development.yml/badge.svg)](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/actions/workflows/development.yml)
[![Maven Central Version](https://img.shields.io/maven-central/v/dev.bpm-crafters.process-engine-adapters/process-engine-adapter-camunda-platform-c7-bom)](https://maven-badges.herokuapp.com/maven-central/dev.bpm-crafters.process-engine-adapters/process-engine-adapter-camunda-platform-c7-bom)
[![Camunda Platform 7](https://img.shields.io/badge/Compatible%20with-Camunda%20Platform%207-26d07c)](https://img.shields.io/badge/Compatible%20with-Camunda%20Platform%207-26d07c)

## Purpose of the library

This library provides an adapter implementation of Process Engine API for Camunda 7 process engine. 

## Compatibility

| Adapter-7 Version                                                                                     | Camunda 7 Version | API Version |
|-------------------------------------------------------------------------------------------------------|-------------------|-------------|
| [2026.11.3](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.11.3) | 7.24.0            | 1.8         |
| [2026.11.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.11.2) | 7.24.0            | 1.8         |
| [2026.11.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.11.1) | 7.24.0            | 1.7         |
| [2026.10.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.10.1) | 7.24.0            | 1.7         |
| [2026.09.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.09.2) | 7.24.0            | 1.7         |
| [2026.09.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.09.1) | 7.24.0            | 1.7         |
| [2026.07.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.07.01) | 7.24.0            | 1.7         |
| [2026.06.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.06.2) | 7.24.0            | 1.7         |
| [2026.06.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.06.1) | 7.24.0            | 1.6         |
| [2026.04.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.04.2) | 7.24.0            | 1.5         |
| [2026.04.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.04.1) | 7.24.0            | 1.5         |
| [2026.02.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2026.02.1) | 7.24.0            | 1.5         |
| [2025.11.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2025.11.1) | 7.24.0            | 1.4         |
| [2025.08.3](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2025.08.3) | 7.23.0            | 1.3         |
| [2025.08.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2025.08.2) | 7.23.0            | 1.3         |
| [2025.08.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2025.08.1) | 7.23.0            | 1.3         |
| [2025.07.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-7/releases/tag/2025.07.1) | 7.23.0            | 1.3         |


## 📚 Documentation

The documentation can be found [here](https://bpm-crafters.github.io/process-engine-api-docs/stable/) or in its
respective [repository](https://github.com/bpm-crafters/process-engine-api-docs).


## Usage

If you want to start usage, please add the BOM to your Maven project and add the corresponding adapter implementation:

```xml
<dependency>
  <groupId>dev.bpm-crafters.process-engine-adapters</groupId>
  <artifactId>process-engine-adapter-camunda-platform-c7-bom</artifactId>
  <version>${process-engine-adapter-camunda-7.version}</version>
  <scope>import</scope>
  <type>pom</type>
</dependency>
```
## Anatomy

The library contains of the following Maven modules:

- `process-engine-adapter-camunda-platform-c7-embedded-core`: Camunda 7 Platform Embedded Adapter implementation 
- `process-engine-adapter-camunda-platform-c7-embedded-spring-boot-starter`: Camunda 7 Platform Embedded Adapter Spring Boot Starter 
- `process-engine-adapter-camunda-platform-c7-remote-core`: Camunda 7 Platform Remote Adapter implementation 
- `process-engine-adapter-camunda-platform-c7-remote-spring-boot-starter`: Camunda 7 Platform Remote Adapter Spring Boot Starter
- `process-engine-adapter-camunda-platform-c7-embedded-testing`: Camunda 7 Platform Embedded Adapter Testing
- `process-engine-adapter-camunda-platform-c7-remote-testing`: Camunda 7 Platform Remote Adapter Testing
- `process-engine-adapter-camunda-platform-c7-bom`: Maven BOM containing dependency definitions.

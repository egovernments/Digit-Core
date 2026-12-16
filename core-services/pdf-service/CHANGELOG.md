# Changelog
All notable changes to this module will be documented in this file.

## Unreleased
- Variables used in `derived` mapping formulas are read as numbers. A value that is not a number fails the request with the name of the variable.

## 1.2.3 - 2023-09-13
Central Instance Library Integration

## 1.2.2 - 2023-03-15
- Fixes bug where _create API creates duplicate PDF for each request.

## 1.2.1 - 2022-08-09
- Fixed localisation cache issue.

## 1.2.0 - 2022-04-20
- Enhance pdf service to support bulk pdf creation.

## 1.1.6 - 2022-01-13
- Updated to log4j2 version 2.17.1

## 1.1.6 - 2021-12-03
- Fixed Language switch isue.

## 1.1.5 - 2021-09-24
- Added support for punjabi and odiya language.

## 1.1.4 - 2021-05-11
- Fixed security issue.

## 1.1.3 - 2021-03-17
- Optimisied the service by reducing the localisation service call

## 1.1.2 - 2021-02-26
- Updated domain name in application.properties

## 1.1.1 -2021-01-12
- Handled special character as input in PDF

## 1.1.0 - 2020-19-06
- Added PDF service to generate PDFs at server based on configs     
- Current Express version `4.13.3`
- Current pdfmake version `0.1.56`
- Current Kafka-node version `4.1.3`

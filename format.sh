#!/bin/sh
set -e

./gradlew --write-locks lockClasspath

./gradlew spotlessApply

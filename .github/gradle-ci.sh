#!/bin/sh
# Hosted runners build once. Share the Gradle JVM with Kotlin instead of starting a separate compiler
# daemon. Keep the larger heap and throughput-oriented garbage collector off developer machines.
exec ./gradlew '-Dorg.gradle.jvmargs=-Xmx5g -XX:+UseParallelGC -Dfile.encoding=UTF-8' \
    -Pkotlin.compiler.execution.strategy=in-process "$@"

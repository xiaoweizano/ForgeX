name: CI

on:
  push:
    branches: [main]
  pull_request:

permissions:
  contents: read

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout
        uses: actions/checkout@v4
<#if build.system == "maven">
      - name: Set up JDK
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "${build.javaVersion}"
          cache: maven
      - name: Build and test
        run: mvn -B -ntp verify
<#elseif build.system == "gradle">
      - name: Set up JDK
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "${build.javaVersion}"
      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@v4
      - name: Build and test
        run: gradle build
<#elseif build.system == "npm">
      - name: Set up Node.js
        uses: actions/setup-node@v4
        with:
          node-version: "22"
      - name: Install dependencies
        run: npm install
      - name: Build and test
        run: npm test
<#elseif build.system == "pip">
      - name: Set up Python
        uses: actions/setup-python@v5
        with:
          python-version: "3.12"
      - name: Install test dependency
        run: python -m pip install pytest==8.3.4
      - name: Test
        run: python -m pytest
<#elseif build.system == "go">
      - name: Set up Go
        uses: actions/setup-go@v5
        with:
          go-version: "1.22.x"
      - name: Test
        run: go test ./...
<#elseif build.system == "dotnet">
      - name: Set up .NET
        uses: actions/setup-dotnet@v4
        with:
          dotnet-version: "10.x"
      - name: Build
        run: dotnet build --nologo
<#else>
      - name: Unsupported build system
        run: |
          echo "No CI recipe for build system '${build.system}'."
          exit 1
</#if>

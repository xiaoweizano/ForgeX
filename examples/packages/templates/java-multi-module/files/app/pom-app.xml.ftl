<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>${project.groupId?xml}</groupId>
        <artifactId>${project.artifactId?xml}-parent</artifactId>
        <version>${project.version?xml}</version>
    </parent>

    <artifactId>${project.artifactId?xml}-app</artifactId>
    <name>${project.name?xml} App</name>

    <dependencies>
        <dependency>
            <groupId>${project.groupId?xml}</groupId>
            <artifactId>${project.artifactId?xml}-core</artifactId>
        </dependency>
    </dependencies>
</project>

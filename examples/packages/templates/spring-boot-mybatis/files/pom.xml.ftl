<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>${springBootVersion?xml}</version>
        <relativePath/>
    </parent>

    <groupId>${project.groupId?xml}</groupId>
    <artifactId>${project.artifactId?xml}</artifactId>
    <version>${project.version?xml}</version>
    <name>${project.name?xml}</name>
    <description><#if project.description??>${project.description?xml}</#if></description>

    <properties>
        <java.version>${javaVersion?xml}</java.version>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>

    <dependencies>
<#if ((parameters.database)!"h2") == "mysql">
        <!-- Production driver for the MySQL database profile. Pinned to the same version as the
             ForgeX compatibility catalog (mysql-connector-j). -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <version>9.7.0</version>
            <scope>runtime</scope>
        </dependency>
</#if>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>

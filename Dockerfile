# Step 1: build the API. The tests run separately, because they need the database.
FROM maven:3.10.3-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -ntp dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=lib
COPY src/main src/main
RUN mvn -B -ntp package -Dmaven.test.skip=true

# Step 2: keep only what's needed to run it. Alpine is a very small Linux, so there is
# less in the image that could have security problems.
FROM eclipse-temurin:25-jre-alpine
# Install security fixes released since that image was made.
RUN apk upgrade --no-cache
WORKDIR /app
COPY --from=build /build/lib lib
COPY --from=build /build/target/buildledger.jar .
# Don't run as the administrator
USER 1000
CMD ["java", "-cp", "buildledger.jar:lib/*", "com.buildledger.App"]

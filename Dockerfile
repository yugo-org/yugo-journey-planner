FROM maven:3.9.9-eclipse-temurin-21 AS build

WORKDIR /workspace

COPY yugo-commons yugo-commons
RUN mvn -q -f yugo-commons/pom.xml -DskipTests -Djava.version=21 -Dmaven.compiler.release=21 install
COPY yugo-journey-planner yugo-journey-planner
RUN mvn -q -f yugo-journey-planner/pom.xml -DskipTests -Djava.version=21 -Dmaven.compiler.release=21 package

FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

COPY --from=build /workspace/yugo-journey-planner/target/*.jar /app/app.jar

EXPOSE 8085

ENTRYPOINT ["java", "-jar", "/app/app.jar"]

///usr/bin/env -S -u TORNADOVM_HOME jbang "$0" "$@" ; exit $?
//JAVA 25+
//DESCRIPTION Soft creatures learn to walk while you look: 2,048 at once, in Java on the GPU. Quarkus, jitNN, TornadoVM
//DEPS io.quarkus:quarkus-bom:4.0.1@pom
//DEPS io.quarkus:quarkus-rest-jackson
//DEPS io.quarkus:quarkus-websockets-next
//DEPS ai.beestream:jitnn-nn:0.3.0
//DEPS io.github.beehive-lab:tornado-api:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-runtime:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-drivers-cuda:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-drivers-metal:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-cublas:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-cudnn:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-mlx:8.3.1-jdk22plus
//SOURCES src/main/java/demo/walk/Body.java
//SOURCES src/main/java/demo/walk/Evolution.java
//SOURCES src/main/java/demo/walk/Life.java
//SOURCES src/main/java/demo/walk/Main.java
//SOURCES src/main/java/demo/walk/Nursery.java
//SOURCES src/main/java/demo/walk/NurseryApi.java
//SOURCES src/main/java/demo/walk/NurserySocket.java
//SOURCES src/main/java/demo/walk/Race.java
//SOURCES src/main/java/demo/walk/Start.java
//FILES META-INF/resources/app.js=src/main/resources/META-INF/resources/app.js
//FILES META-INF/resources/index.html=src/main/resources/META-INF/resources/index.html
//FILES META-INF/resources/style.css=src/main/resources/META-INF/resources/style.css
//FILES application.properties=src/main/resources/application.properties
//FILES code/Life.java=src/main/java/demo/walk/Life.java
//FILES code/Evolution.java=src/main/java/demo/walk/Evolution.java
//COMPILE_OPTIONS -parameters
//RUNTIME_OPTIONS --enable-native-access=ALL-UNNAMED -XX:MaxDirectMemorySize=16g

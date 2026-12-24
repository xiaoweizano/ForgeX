{
  "name": "${project.artifactId}-service",
  "version": "${project.version}",
  "private": true,
  "main": "dist/main.js",
  "scripts": {
    "build": "tsc -p tsconfig.json"
  },
  "dependencies": {
    "${project.artifactId}-event-bus": "${project.version}"
  }
}

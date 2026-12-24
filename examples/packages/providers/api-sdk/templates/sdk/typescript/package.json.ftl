{
  "name": "${project.artifactId}-sdk",
  "version": "${project.version}",
  "private": true,
  "type": "module",
  "main": "dist/client.js",
  "types": "dist/client.d.ts",
  "scripts": {
    "build": "tsc"
  },
  "devDependencies": {
    "@types/node": "22.15.3",
    "typescript": "5.8.3"
  }
}

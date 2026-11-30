import { copyFile, mkdir } from "node:fs/promises";
const output = new URL("dist/", import.meta.url);
await mkdir(output, { recursive: true });
for (const [source, target] of [
  ["src/app.css", "app.css"],
  ["src/index.html", "index.html"],
]) {
  await copyFile(new URL(source, import.meta.url), new URL(target, output));
}

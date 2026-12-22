/**
 * Greets a name; kept trivial on purpose so the generated test has something real to assert.
 */
export function greet(name: string | null | undefined): string {
  if (name === null || name === undefined || name.trim().length === 0) {
    return 'Hello, stranger';
  }
  return 'Hello, ' + name.trim();
}

export function main(): void {
  console.log(greet('world'));
}

main();

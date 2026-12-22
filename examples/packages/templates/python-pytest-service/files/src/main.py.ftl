"""Greets a name; kept trivial on purpose so the generated test has something real to assert."""


def greet(name):
    if name is None or not str(name).strip():
        return "Hello, stranger"
    return "Hello, " + str(name).strip()

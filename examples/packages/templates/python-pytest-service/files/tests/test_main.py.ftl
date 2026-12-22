from main import greet


def test_greets_a_name():
    assert greet("  ForgeX  ") == "Hello, ForgeX"


def test_falls_back_to_stranger_for_blank_names():
    assert greet("   ") == "Hello, stranger"

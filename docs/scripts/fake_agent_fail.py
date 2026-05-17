import sys
import time


def main() -> int:
    print("fake agent: start")
    time.sleep(0.5)
    print("fake agent: stdout line before fail")
    time.sleep(0.5)
    print("fake agent: something went wrong", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())

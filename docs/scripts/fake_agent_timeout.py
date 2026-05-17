import sys
import time


def main() -> int:
    print("fake agent: start timeout demo")
    sys.stdout.flush()
    time.sleep(30)
    print("fake agent: should not reach here when timeout is short")
    return 0


if __name__ == "__main__":
    sys.exit(main())

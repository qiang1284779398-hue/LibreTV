#include <stdio.h>
#include <unistd.h>

int main(int argc, char **argv) {
    printf("GRAVITY_POCKET_NATIVE_EXEC_OK\n");
    printf("pid=%ld\n", (long)getpid());
    printf("arg=%s\n", argc > 1 ? argv[1] : "(none)");
    return 0;
}

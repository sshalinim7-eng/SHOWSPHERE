#include <stdio.h>
#include <stdlib.h>
#include <math.h>
int main(int argc, char **argv) {
    if (argc != 3) { fprintf(stderr,"Usage: split <total_amount> <member_count>\n"); return 2; }
    char *end1, *end2; double amount=strtod(argv[1],&end1); long count=strtol(argv[2],&end2,10);
    if (*end1!='\0'||*end2!='\0'||!isfinite(amount)||amount<0||count<1||count>500) { fprintf(stderr,"Invalid amount or member count.\n"); return 2; }
    long long cents=(long long)llround(amount*100.0); long long base=cents/count, remainder=cents%count;
    for(long i=0;i<count;i++) printf("%ld %.2f\n",i+1,(base+(i<remainder?1:0))/100.0);
    return 0;
}

#include <stdint.h>

uintptr_t HGNewRequest(void);
void HGCancel(uintptr_t token);
void HGDeleteRequest(uintptr_t token);
char *HGCall(uintptr_t token, const char *directory, const char *request);
void HGReleaseMedia(const char *id);
void HGResetMedia(void);
void HGFree(void *pointer);

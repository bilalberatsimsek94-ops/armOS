/*
 * armOS Android 5/6 (API 21-23) uyumluluk shim'i
 * Yeni NDK (API 24+) ile derlenmis Termux/QEMU ikililerinin ihtiyac duydugu
 * ama eski bionic libc'te bulunmayan sembolleri saglar.
 * Uygulama baslarken qemu'dan ONCE dlopen() ile yuklenir.
 */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <stdarg.h>
#include <errno.h>
#include <unistd.h>
#include <fcntl.h>
#include <dlfcn.h>
#include <sys/types.h>
#include <sys/socket.h>
#include <sys/ioctl.h>
#include <net/if.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include <grp.h>
#include <pwd.h>

/* ---------- string.h ---------- */
char *strchrnul(const char *s, int c)
{
    const char ch = (char)c;
    while (*s && *s != ch) s++;
    return (char *)s;
}

/* ---------- fortify (_chk) ---------- */
ssize_t __write_chk(int fd, const void *buf, size_t count, size_t bos)
{
    if (count > bos) { errno = EOVERFLOW; return -1; }
    return write(fd, buf, count);
}

ssize_t __pwrite_chk(int fd, const void *buf, size_t count, off_t offset, size_t bos)
{
    if (count > bos) { errno = EOVERFLOW; return -1; }
    return pwrite(fd, buf, count, offset);
}

size_t __fwrite_chk(const void *ptr, size_t size, size_t nmemb, FILE *stream, size_t bos)
{
    return fwrite(ptr, size, nmemb, stream);
}

ssize_t __read_chk(int fd, void *buf, size_t count, size_t bos)
{
    if (count > bos) { errno = EOVERFLOW; return -1; }
    return read(fd, buf, count);
}

ssize_t __pread_chk(int fd, void *buf, size_t count, off_t offset, size_t bos)
{
    if (count > bos) { errno = EOVERFLOW; return -1; }
    return pread(fd, buf, count, offset);
}

char *__strcpy_chk(char *dst, const char *src, size_t bos)
{
    return strcpy(dst, src);
}

char *__strcat_chk(char *dst, const char *src, size_t bos)
{
    return strcat(dst, src);
}

void *__memcpy_chk(void *dst, const void *src, size_t n, size_t bos)
{
    return memcpy(dst, src, n);
}

void *__memset_chk(void *dst, int c, size_t n, size_t bos)
{
    return memset(dst, c, n);
}

int __vsnprintf_chk(char *s, size_t n, int flag, size_t slen, const char *fmt, va_list ap)
{
    return vsnprintf(s, n, fmt, ap);
}

int __snprintf_chk(char *s, size_t n, int flag, size_t slen, const char *fmt, ...)
{
    va_list ap; int r;
    va_start(ap, fmt); r = vsnprintf(s, n, fmt, ap); va_end(ap);
    return r;
}

int __vsprintf_chk(char *s, int flag, size_t slen, const char *fmt, va_list ap)
{
    return vsprintf(s, fmt, ap);
}

int __sprintf_chk(char *s, int flag, size_t slen, const char *fmt, ...)
{
    va_list ap; int r;
    va_start(ap, fmt); r = vsprintf(s, fmt, ap); va_end(ap);
    return r;
}

/* ---------- 64-bit dosya G/Ç (SDL2 vb.) ---------- */
FILE *fopen64(const char *path, const char *mode)
{
    return fopen(path, mode);
}

int fseeko64(FILE *stream, off64_t offset, int whence)
{
    return fseeko(stream, (off_t)offset, whence);
}

off64_t ftello64(FILE *stream)
{
    return (off64_t)ftello(stream);
}

/* Android 24 oncesi basliklarda struct ifaddrs yok; bionic'in duzeniyle tanimla */
struct ifaddrs {
    struct ifaddrs  *ifa_next;
    char            *ifa_name;
    unsigned int     ifa_flags;
    struct sockaddr *ifa_addr;
    struct sockaddr *ifa_netmask;
    union {
        struct sockaddr *ifu_broadaddr;
        struct sockaddr *ifu_dstaddr;
    } ifa_ifu;
    void            *ifa_data;
};
int getifaddrs(struct ifaddrs **ifap);
void freeifaddrs(struct ifaddrs *ifa);

/* ---------- genisletilmis POSIX (API 24+) ---------- */
/* Eski libc'te varsa gercek islevi kullan, yoksa guvenli yedek don. */

int getgrgid_r(gid_t gid, struct group *grp, char *buf, size_t buflen, struct group **result)
{
    *result = NULL;
    return 0; /* bulunamadi: cagiranlar yedek yola duser */
}

int getgrnam_r(const char *name, struct group *grp, char *buf, size_t buflen, struct group **result)
{
    *result = NULL;
    return 0;
}

/* getifaddrs: eski Android'de yok; SIOCGIFCONF ile basit uygulama (yalniz loopback + arayuz adlari) */
int getifaddrs(struct ifaddrs **ifap)
{
    int fd;
    struct ifconf ifc;
    struct ifreq reqs[16];
    struct ifaddrs *head = NULL, *tail = NULL;
    int n, i;

    if (!ifap) { errno = EINVAL; return -1; }
    *ifap = NULL;
    fd = socket(AF_INET, SOCK_DGRAM, 0);
    if (fd < 0) return -1;
    memset(&ifc, 0, sizeof(ifc));
    ifc.ifc_len = sizeof(reqs);
    ifc.ifc_req = reqs;
    if (ioctl(fd, SIOCGIFCONF, &ifc) < 0) {
        close(fd);
        return -1;
    }
    n = ifc.ifc_len / (int)sizeof(struct ifreq);
    for (i = 0; i < n; i++) {
        struct ifaddrs *ifa = (struct ifaddrs *)calloc(1, sizeof(struct ifaddrs));
        struct sockaddr_in *sin = (struct sockaddr_in *)calloc(1, sizeof(struct sockaddr_in));
        if (!ifa || !sin) { free(ifa); free(sin); break; }
        ifa->ifa_name = strdup(reqs[i].ifr_name);
        ifa->ifa_flags = IFF_UP | IFF_RUNNING | (strcmp(reqs[i].ifr_name, "lo") == 0 ? IFF_LOOPBACK : 0);
        sin->sin_family = AF_INET;
        sin->sin_addr = ((struct sockaddr_in *)&reqs[i].ifr_addr)->sin_addr;
        ifa->ifa_addr = (struct sockaddr *)sin;
        ifa->ifa_netmask = NULL;
        ifa->ifa_next = NULL;
        if (tail) tail->ifa_next = ifa; else head = ifa;
        tail = ifa;
    }
    close(fd);
    *ifap = head;
    return 0;
}

void freeifaddrs(struct ifaddrs *ifa)
{
    while (ifa) {
        struct ifaddrs *nx = ifa->ifa_next;
        free(ifa->ifa_name);
        free(ifa->ifa_addr);
        free(ifa->ifa_netmask);
        free(ifa->ifa_ifu.ifu_broadaddr);
        free(ifa->ifa_data);
        free(ifa);
        ifa = nx;
    }
}

/* in6addr_any / in6addr_loopback: NDK bunlari LIBC_N (API 24) surumuyle isaretler;
   eski bionic'te sembol LIBC (temel) surumunde oldugundan burada yeniden saglamak guvenlidir */
/* in6addr_any / in6addr_loopback: compat_asm.S icinde tanimlanir */

/* Android 8+ (API 26) sembolleri — bazi yeni kutuphaneler icin hazir bulunsun */
ssize_t __pread64_chk(int fd, void *buf, size_t count, off64_t offset, size_t bos)
{
    if (count > bos) { errno = EOVERFLOW; return -1; }
    return pread(fd, buf, count, (off_t)offset);
}

ssize_t __pwrite64_chk(int fd, const void *buf, size_t count, off64_t offset, size_t bos)
{
    if (count > bos) { errno = EOVERFLOW; return -1; }
    return pwrite(fd, buf, count, (off_t)offset);
}

ssize_t __readlinkat_chk(int dirfd, const char *path, char *buf, size_t bufsize, size_t bos)
{
    if (bufsize > bos) { errno = EOVERFLOW; return -1; }
    return readlinkat(dirfd, path, buf, bufsize);
}

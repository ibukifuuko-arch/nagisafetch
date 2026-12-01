# Maintainer: 伊吹风子 <fuko@mcpcnav.cn>
# 仅作打包示例，未发布到 AUR（AUR 已停止新用户注册）。
# pkgver 与 sha256sums 在打 tag 之后手动对齐，不会自动跟随源码里的 __version__。
pkgname=nagisafetch
pkgver=1.0.3
pkgrel=1
pkgdesc="Zero-dependency, themeable system information tool written in Python"
arch=('any')
url="https://github.com/ibukifuuko-arch/nagisafetch"
license=('MIT')
depends=('python')
source=("$pkgname-$pkgver.tar.gz::https://github.com/ibukifuuko-arch/nagisafetch/archive/refs/tags/v$pkgver.tar.gz")
sha256sums=('58c02073d64bf1abb8e43efaa8d8bf8a8d65d5cc1e58f28b3a222b07c5880508')

package() {
    cd "$srcdir/nagisafetch-$pkgver"
    install -Dm755 nagisafetch "$pkgdir/usr/bin/nagisafetch"
    install -Dm644 LICENSE "$pkgdir/usr/share/licenses/$pkgname/LICENSE"
    install -Dm644 README.md "$pkgdir/usr/share/doc/$pkgname/README.md"
}

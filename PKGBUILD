# Maintainer: 伊吹风子 <fuuko@mcpenav.cn>
# 仅作打包示例，未发布到 AUR（AUR 已停止新用户注册）。
# pkgver 与 sha256sums 在打 tag 之后手动对齐，不会自动跟随源码里的 __version__。
pkgname=nagisafetch
pkgver=1.1.0
pkgrel=1
pkgdesc="Zero-dependency, themeable system information tool written in Python"
arch=('any')
url="https://github.com/ibukifuuko-arch/nagisafetch"
license=('MIT')
depends=('python')
source=("$pkgname-$pkgver.tar.gz::https://github.com/ibukifuuko-arch/nagisafetch/archive/refs/tags/v$pkgver.tar.gz")
sha256sums=('399df94cceaaf1f8e8d24cda29275e146ebf53150cb54423b36b56ecdf349802')

package() {
    cd "$srcdir/nagisafetch-$pkgver"
    install -Dm755 nagisafetch "$pkgdir/usr/bin/nagisafetch"
    install -Dm644 LICENSE "$pkgdir/usr/share/licenses/$pkgname/LICENSE"
    install -Dm644 NOTICE "$pkgdir/usr/share/licenses/$pkgname/NOTICE"
    install -Dm644 README.md "$pkgdir/usr/share/doc/$pkgname/README.md"
}

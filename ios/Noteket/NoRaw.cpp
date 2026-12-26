// Keeps Adobe's DNG SDK, and piex, out of the app.
//
// Skia, with which Compose draws, can open the raw pictures of cameras, and needs them for it. noteket never asks it to:
// pictures are opened by the phone itself (ImageIO, see IosImages.kt). In all of Skia one place leads to them: what opens any
// picture tries SkRawDecoder::Decode when nothing else fits. Here is that function, and it says that it cannot. What the
// app has itself the linker does not look for in a library, so the one of Skia, and all it needs, stays out.
//
// scripts/verify-app.sh looks whether it did. If Skia changes the function, the app has them again, and the build fails there.
#include <memory>

// std::unique_ptr<SkCodec> skiko::SkRawDecoder::Decode(std::unique_ptr<SkStream>, SkCodec::Result*, void*)
// Skia's headers are not here; a unique_ptr is handed over in the same way whatever it points to.
std::unique_ptr<int> noRaw(std::unique_ptr<int> stream, int *result, void *context) __asm__(
    "__ZN5skiko12SkRawDecoder6DecodeENSt3__110unique_ptrI8SkStreamNS0_14default_deleteIS2_EEEEPN7SkCodec6ResultEPv");

__attribute__((used)) std::unique_ptr<int> noRaw(std::unique_ptr<int>, int *result, void *) {
    if (result) *result = 9; // SkCodec::kUnimplemented
    return nullptr;
}

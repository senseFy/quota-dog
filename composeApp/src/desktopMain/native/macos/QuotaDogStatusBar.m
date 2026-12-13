#import <Cocoa/Cocoa.h>
#import <QuartzCore/QuartzCore.h>

typedef void (*QDActionCallback)(void);
typedef void (*QDProviderCallback)(const char *provider);
typedef void (*QDAccountCallback)(const char *accountKey);

// Set to 1 to paint layout containers in loud colors and log sizes.
#define QD_DEBUG_LAYOUT 0

#if QD_DEBUG_LAYOUT
static NSString * const QDStatusBarBuildId = @"panel-v7";

static void QDLog(NSString *format, ...) NS_FORMAT_FUNCTION(1, 2);
static void QDLog(NSString *format, ...) {
    va_list args;
    va_start(args, format);
    NSString *message = [[NSString alloc] initWithFormat:format arguments:args];
    va_end(args);
    NSLog(@"[QDStatusBar] %@", message);
}
#else
#define QDLog(...) ((void)0)
#endif

static const CGFloat QDPanelWidth = 420.0;
static const CGFloat QDPanelMaxHeight = 800.0;
static const CGFloat QDOuterPad = 20.0;
static const CGFloat QDCardPad = 12.0;
static const CGFloat QDAvatarSize = 20.0;
static const CGFloat QDProgressHeight = 4.0;
static const CGFloat QDWindowRowHeight = 22.0;
static const CGFloat QDResetRowHeight = 16.0;
static const CGFloat QDSwitcherHeight = 28.0;
static const CGFloat QDSwitcherInset = 2.0;
static const CGFloat QDFilterFadeWidth = 24.0;
static const CGFloat QDButtonHeight = 28.0;
static const CGFloat QDAccountGap = 12.0;
static const CGFloat QDSectionGap = 12.0;
static const CGFloat QDFooterBottomPad = 10.0;
static const CGFloat QDEmptyContentHeight = 96.0;
static const NSUInteger QDMaxAccounts = 4;
static const NSUInteger QDMaxWindows = 3;
static const NSUInteger QDMaxResetCredits = 4;
static const CGFloat QDAccountRefreshSize = 18.0;
static const CGFloat QDAccountRefreshGap = 4.0;
static const CGFloat QDHeaderRefreshGlyphSize = 15.0;
static const CGFloat QDAccountRefreshGlyphSize = 12.0;
/// Spin bookkeeping key for the header refresh. Account ids always contain a colon.
static NSString * const QDHeaderRefreshKey = @"header";

// Mirrors QdShapes.xs and .sm.
static const CGFloat QDRadiusXs = 4.0;
static const CGFloat QDRadiusSm = 6.0;

// Mirrors QdMotion, in seconds.
static const CFTimeInterval QDMotionFast = 0.10;
static const CFTimeInterval QDMotionInteractive = 0.12;
static const CFTimeInterval QDMotionNormal = 0.18;
static const CFTimeInterval QDMotionSpinner = 0.90;

/// Hover and press washes are the text color at low alpha, so one pair shows on the panel and on
/// its tinted header and footer bands, in either theme.
static const CGFloat QDHoverInkAlpha = 0.06;
static const CGFloat QDPressedInkAlpha = 0.10;

// Compact, Fold full, and One line: a one-line header, then one line per window.
static const CGFloat QDDensePadY = 8.0;
static const CGFloat QDDenseAvatarSize = 16.0;
static const CGFloat QDDenseHeaderHeight = 20.0;
static const CGFloat QDDenseRowHeight = 18.0;
static const CGFloat QDDenseRowGap = 2.0;
static const CGFloat QDDenseBodyGap = 4.0;
static const CGFloat QDDenseBarWidth = 88.0;
static const CGFloat QDDenseValueWidth = 64.0;
static const CGFloat QDDenseResetWidth = 48.0;
static const CGFloat QDDenseColumnGap = 10.0;
static const CGFloat QDFoldIndicatorWidth = 34.0;

/// 80% remaining moon (left lit). Template image so the menu bar tints it.
static NSImage *QDMenuBarMoonImage(void) {
    const CGFloat pointSize = 16.0;
    NSImage *image = [NSImage imageWithSize:NSMakeSize(pointSize, pointSize)
                                    flipped:NO
                             drawingHandler:^BOOL(NSRect dest) {
        CGFloat pad = 1.4;
        CGFloat r = MIN(dest.size.width, dest.size.height) / 2.0 - pad;
        NSPoint c = NSMakePoint(NSMidX(dest), NSMidY(dest));
        CGFloat a = 0.6 * r;

        NSBezierPath *disk = [NSBezierPath bezierPathWithOvalInRect:
            NSMakeRect(c.x - r, c.y - r, r * 2.0, r * 2.0)];
        [[NSColor colorWithCalibratedWhite:0.0 alpha:0.38] setFill];
        [disk fill];

        NSBezierPath *remain = [NSBezierPath bezierPath];
        [remain moveToPoint:NSMakePoint(c.x, c.y + r)];
        // Circle left: top → bottom via 9 o'clock.
        [remain appendBezierPathWithArcWithCenter:c
                                           radius:r
                                       startAngle:90.0
                                         endAngle:270.0
                                        clockwise:NO];
        NSBezierPath *terminator = [NSBezierPath bezierPath];
        [terminator appendBezierPathWithArcWithCenter:NSZeroPoint
                                               radius:1.0
                                           startAngle:270.0
                                             endAngle:90.0
                                            clockwise:NO];
        NSAffineTransform *xf = [NSAffineTransform transform];
        [xf translateXBy:c.x yBy:c.y];
        [xf scaleXBy:a yBy:r];
        [terminator transformUsingAffineTransform:xf];
        [remain appendBezierPath:terminator];
        [remain closePath];
        [[NSColor colorWithCalibratedWhite:0.0 alpha:1.0] setFill];
        [remain fill];
        return YES;
    }];
    image.template = YES;
    return image;
}

#pragma mark - Design tokens (mirrors QdTheme light / dark)

typedef struct {
    NSColor *backgroundElevated;
    NSColor *surface;
    NSColor *surfaceMuted;
    NSColor *surfaceHover;
    NSColor *border;
    NSColor *textPrimary;
    NSColor *textSecondary;
    NSColor *textTertiary;
    NSColor *primary;
    NSColor *primaryHover;
    NSColor *primaryPressed;
    NSColor *onPrimary;
    NSColor *success;
    NSColor *warning;
    NSColor *danger;
    NSColor *meter;
    NSColor *codexAccent;
    NSColor *claudeAccent;
    NSColor *grokAccent;
    NSColor *cursorAccent;
    NSColor *antigravityAccent;
    NSColor *devinAccent;
    NSColor *droidAccent;
    NSColor *ampAccent;
} QDPalette;

static NSColor *QDHex(unsigned int hex) {
    CGFloat r = ((hex >> 16) & 0xFF) / 255.0;
    CGFloat g = ((hex >> 8) & 0xFF) / 255.0;
    CGFloat b = (hex & 0xFF) / 255.0;
    return [NSColor colorWithSRGBRed:r green:g blue:b alpha:1.0];
}

static QDPalette QDLightPalette(void) {
    return (QDPalette){
        .backgroundElevated = QDHex(0xFBFBFB),
        .surface = QDHex(0xFFFFFF),
        .surfaceMuted = QDHex(0xF1F2F1),
        .surfaceHover = QDHex(0xEAEBEA),
        .border = QDHex(0xE4E6E4),
        .textPrimary = QDHex(0x1A1F1C),
        .textSecondary = QDHex(0x5C635E),
        .textTertiary = QDHex(0x8B918C),
        .primary = QDHex(0x5A7D6C),
        .primaryHover = QDHex(0x4E6F60),
        .primaryPressed = QDHex(0x425E51),
        .onPrimary = QDHex(0xF7FAF8),
        .success = QDHex(0x5A7D6C),
        .warning = QDHex(0xB07A2E),
        .danger = QDHex(0xB04A4A),
        .meter = QDHex(0x8FA094),
        .codexAccent = QDHex(0x2A322E),
        .claudeAccent = QDHex(0xB75C2C),
        .grokAccent = QDHex(0x111111),
        .cursorAccent = QDHex(0x3D7A72),
        .antigravityAccent = QDHex(0x3B6FA8),
        .devinAccent = QDHex(0x4C4A6E),
        .droidAccent = QDHex(0xC76B2D),
        .ampAccent = QDHex(0xB83D32),
    };
}

static QDPalette QDDarkPalette(void) {
    return (QDPalette){
        .backgroundElevated = QDHex(0x171B19),
        .surface = QDHex(0x1C211E),
        .surfaceMuted = QDHex(0x252A27),
        .surfaceHover = QDHex(0x2E3430),
        .border = QDHex(0x313833),
        .textPrimary = QDHex(0xE6EAE7),
        .textSecondary = QDHex(0xA8B0AB),
        .textTertiary = QDHex(0x7A837E),
        .primary = QDHex(0x8FB5A1),
        .primaryHover = QDHex(0x9FC0AE),
        .primaryPressed = QDHex(0x7AA38E),
        .onPrimary = QDHex(0x121614),
        .success = QDHex(0x8FB5A1),
        .warning = QDHex(0xC9A06A),
        .danger = QDHex(0xD08888),
        .meter = QDHex(0x6B7F72),
        .codexAccent = QDHex(0xD2D7D4),
        .claudeAccent = QDHex(0xE0936C),
        .grokAccent = QDHex(0xE6E6E6),
        .cursorAccent = QDHex(0x6BB8AE),
        .antigravityAccent = QDHex(0x8AB0D8),
        .devinAccent = QDHex(0xB0AFD6),
        .droidAccent = QDHex(0xE29A6B),
        .ampAccent = QDHex(0xE58278),
    };
}

static BOOL QDIsDarkAppearance(void) {
    NSAppearance *appearance = NSApp.effectiveAppearance;
    NSAppearanceName name = [appearance bestMatchFromAppearancesWithNames:@[
        NSAppearanceNameAqua,
        NSAppearanceNameDarkAqua,
    ]];
    return [name isEqualToString:NSAppearanceNameDarkAqua];
}

static BOOL QDResolveDarkTheme(NSDictionary *state) {
    id value = state[@"darkTheme"];
    if ([value respondsToSelector:@selector(boolValue)]) {
        return [value boolValue];
    }
    return QDIsDarkAppearance();
}

static QDPalette QDPaletteForDark(BOOL dark) {
    return dark ? QDDarkPalette() : QDLightPalette();
}

static NSColor *QDUsageFill(NSInteger usedPct, QDPalette palette) {
    if (usedPct >= 90) return palette.danger;
    if (usedPct >= 70) return palette.warning;
    return palette.meter;
}

/** Matches Kotlin DashboardLayout — default Cards when missing/unknown. */
static NSString *QDLayoutName(NSDictionary *state) {
    id value = state[@"layout"];
    return [value isKindOfClass:[NSString class]] ? (NSString *)value : @"Cards";
}

/** Compact, Fold full, and One line draw one line per window; Cards keeps the original panel. */
static BOOL QDIsDenseLayout(NSDictionary *state) {
    return ![QDLayoutName(state) isEqualToString:@"Cards"];
}

/** Matches Kotlin UsageDisplayMode — default Used when missing/unknown. */
static BOOL QDIsRemainingDisplayMode(NSDictionary *state) {
    NSString *mode = nil;
    id value = state[@"usageDisplayMode"];
    if ([value isKindOfClass:[NSString class]]) {
        mode = (NSString *)value;
    }
    return [mode isEqualToString:@"Remaining"];
}

static NSColor *QDProviderAccent(NSString *provider, QDPalette palette) {
    if ([provider isEqualToString:@"CLAUDE_CODE"]) return palette.claudeAccent;
    if ([provider isEqualToString:@"GROK"]) return palette.grokAccent;
    if ([provider isEqualToString:@"CURSOR"]) return palette.cursorAccent;
    if ([provider isEqualToString:@"ANTIGRAVITY"]) return palette.antigravityAccent;
    if ([provider isEqualToString:@"DEVIN"]) return palette.devinAccent;
    if ([provider isEqualToString:@"DROID"]) return palette.droidAccent;
    if ([provider isEqualToString:@"AMP"]) return palette.ampAccent;
    return palette.codexAccent;
}

// Path data from composeResources/drawable/provider_*.xml (lobehub icons-static-svg 1.88.0).
static NSString * const kQDPathCodex =
    @"M8.086,0.457a6.105,6.105 0,0 1,3.046 -0.415c1.333,0.153 2.521,0.72 3.564,1.7a0.117,0.117 0,0 0,0.107 0.029c1.408,-0.346 2.762,-0.224 4.061,0.366l0.063,0.03l0.154,0.076c1.357,0.703 2.33,1.77 2.918,3.198c0.278,0.679 0.418,1.388 0.421,2.126a5.655,5.655 0,0 1,-0.18 1.631a0.167,0.167 0,0 0,0.04 0.155a5.982,5.982 0,0 1,1.578 2.891c0.385,1.901 -0.01,3.615 -1.183,5.14l-0.182,0.22a6.063,6.063 0,0 1,-2.934 1.851a0.162,0.162 0,0 0,-0.108 0.102c-0.255,0.736 -0.511,1.364 -0.987,1.992c-1.199,1.582 -2.962,2.462 -4.948,2.451c-1.583,-0.008 -2.986,-0.587 -4.21,-1.736a0.145,0.145 0,0 0,-0.14 -0.032c-0.518,0.167 -1.04,0.191 -1.604,0.185a5.924,5.924 0,0 1,-2.595 -0.622a6.058,6.058 0,0 1,-2.146 -1.781c-0.203,-0.269 -0.404,-0.522 -0.551,-0.821a7.74,7.74 0,0 1,-0.495 -1.283a6.11,6.11 0,0 1,-0.017 -3.064a0.166,0.166 0,0 0,0.008 -0.074a0.115,0.115 0,0 0,-0.037 -0.064a5.958,5.958 0,0 1,-1.38 -2.202a5.196,5.196 0,0 1,-0.333 -1.589a6.915,6.915 0,0 1,0.188 -2.132c0.45,-1.484 1.309,-2.648 2.577,-3.493c0.282,-0.188 0.55,-0.334 0.802,-0.438c0.286,-0.12 0.573,-0.22 0.861,-0.304a0.129,0.129 0,0 0,0.087 -0.087A6.016,6.016 0,0 1,5.635 2.31C6.315,1.464 7.132,0.846 8.086,0.457zM7.282,8.307a0.848,0.848 0,0 0,-1.473 0.842l1.694,2.965l-1.688,2.848a0.849,0.849 0,0 0,1.46 0.864l1.94,-3.272a0.849,0.849 0,0 0,0.007 -0.854L7.282,8.307zM12.728,14.547a0.849,0.849 0,0 0,0 1.695h4.848a0.849,0.849 0,0 0,0 -1.696H12.728z";

static NSString * const kQDPathClaudeCode =
    @"M20.998,10.949H24v3.102h-3v3.028h-1.487V20H18v-2.921h-1.487V20H15v-2.921H9V20H7.488v-2.921H6V20H4.487v-2.921H3V14.05H0v-3.101h3V5h17.998v5.949zM6,10.949h1.488V8.102H6v2.847zM16.51,10.949H18V8.102h-1.49v2.847z";

static NSString * const kQDPathGrok =
    @"M9.27,15.29l7.978,-5.897c0.391,-0.29 0.95,-0.177 1.137,0.272c0.98,2.369 0.542,5.215 -1.41,7.169c-1.951,1.954 -4.667,2.382 -7.149,1.406l-2.711,1.257c3.889,2.661 8.611,2.003 11.562,-0.953c2.341,-2.344 3.066,-5.539 2.388,-8.42l0.006,0.007c-0.983,-4.232 0.242,-5.924 2.75,-9.383c0.06,-0.082 0.12,-0.164 0.179,-0.248l-3.301,3.305v-0.01L9.267,15.292M7.623,16.723c-2.792,-2.67 -2.31,-6.801 0.071,-9.184c1.761,-1.763 4.647,-2.483 7.166,-1.425l2.705,-1.25a7.808,7.808 0,0 0,-1.829 -1A8.975,8.975 0,0 0,5.984 5.83c-2.533,2.536 -3.33,6.436 -1.962,9.764c1.022,2.487 -0.653,4.246 -2.34,6.022c-0.599,0.63 -1.199,1.259 -1.682,1.925l7.62,-6.815";

static NSString * const kQDPathCursor =
    @"M22.106,5.68L12.5,0.135a0.998,0.998 0,0 0,-0.998 0L1.893,5.68a0.84,0.84 0,0 0,-0.419 0.726v11.186c0,0.3 0.16,0.577 0.42,0.727l9.607,5.547a0.999,0.999 0,0 0,0.998 0l9.608,-5.547a0.84,0.84 0,0 0,0.42 -0.727V6.407a0.84,0.84 0,0 0,-0.42 -0.726zm-0.603,1.176L12.228,22.92c-0.063,0.108 -0.228,0.064 -0.228,-0.061V12.34a0.59,0.59 0,0 0,-0.295 -0.51l-9.11,-5.26c-0.107,-0.062 -0.063,-0.228 0.062,-0.228h18.55c0.264,0 0.428,0.286 0.296,0.514z";

static NSString * const kQDPathAntigravity =
    @"M21.751,22.607c1.34,1.005 3.35,0.335 1.508,-1.508C17.73,15.74 18.904,1 12.037,1 5.17,1 6.342,15.74 0.815,21.1c-2.01,2.009 0.167,2.511 1.507,1.506 5.192,-3.517 4.857,-9.714 9.715,-9.714 4.857,0 4.522,6.197 9.714,9.715z";

// Devin mark from lobehub icons-static-svg 1.95.0 (icons/devin.svg).
static NSString * const kQDPathDevin =
    @"M2.033 9.867l2.554 1.483a.589.589 0 00.592 0l2.554-1.483.01-.008a.608.608 0 00.11-.084l.013-.015a.631.631 0 00.076-.1c.003-.005.008-.01.01-.016a.558.558 0 00.052-.125l.007-.028a.611.611 0 00.019-.14V7.868c0-.572.307-1.105.8-1.392a1.595 1.595 0 011.598 0l1.277.742a.54.54 0 00.129.053l.028.01c.044.01.088.015.133.016h.006l.013-.002a.587.587 0 00.27-.074l.011-.004 2.554-1.483a.596.596 0 00.297-.516V2.253a.595.595 0 00-.297-.516L12.293.257a.587.587 0 00-.591 0L9.148 1.737l-.01.01a.609.609 0 00-.109.083l-.014.015a.632.632 0 00-.076.1c-.003.005-.008.01-.01.016a.57.57 0 00-.052.124l-.007.028a.612.612 0 00-.018.14v1.483c0 .572-.307 1.105-.8 1.393a1.597 1.597 0 01-1.599 0l-1.276-.742a.603.603 0 00-.13-.053l-.028-.008a.658.658 0 00-.133-.018h-.02a.57.57 0 00-.269.074c-.003.002-.008.002-.012.005L2.033 5.872a.596.596 0 00-.297.515v2.966c0 .213.113.41.297.515z M15.943 10.607a1.596 1.596 0 011.599 0l1.276.74c.041.025.085.04.13.055l.028.008c.043.01.088.016.133.018h.005c.005 0 .01-.002.014-.003a.474.474 0 00.122-.016l.021-.005a.616.616 0 00.126-.052c.004-.002.009-.002.013-.005l2.554-1.482a.597.597 0 00.297-.516V6.383a.596.596 0 00-.297-.515l-2.552-1.483a.587.587 0 00-.592 0l-2.553 1.482-.011.008a.61.61 0 00-.108.084l-.014.016a.637.637 0 00-.076.1c-.003.005-.008.01-.01.016a.57.57 0 00-.052.124l-.007.029a.612.612 0 00-.018.14v1.482c0 .572-.307 1.105-.8 1.393a1.597 1.597 0 01-1.599 0l-1.276-.742a.584.584 0 00-.13-.053l-.028-.008a.62.62 0 00-.133-.018h-.02a.587.587 0 00-.269.074l-.012.004L9.15 10a.596.596 0 00-.296.516v2.966c0 .212.112.409.296.515l2.554 1.483s.008.002.012.005c.04.022.082.04.126.052l.02.004a.57.57 0 00.123.017l.014.002h.006c.054 0 .108-.01.16-.025a.587.587 0 00.13-.054l1.277-.741a1.597 1.597 0 012.398 1.392v1.482c0 .049.007.095.019.14l.007.028a.619.619 0 00.051.125c.004.006.008.01.01.016a.6.6 0 00.076.1l.014.015c.033.032.069.06.108.084.004.002.006.006.011.008l2.554 1.483a.59.59 0 00.593 0l2.554-1.483a.597.597 0 00.296-.516v-2.965a.595.595 0 00-.296-.516l-2.554-1.483s-.008-.002-.012-.005a.54.54 0 00-.126-.051c-.007-.003-.013-.003-.02-.005a.635.635 0 00-.125-.017h-.018a.557.557 0 00-.16.026.588.588 0 00-.13.053l-1.276.742a1.595 1.595 0 01-1.598 0 1.615 1.615 0 010-2.785l-.005-.001z M14.848 18.265l-2.554-1.482-.012-.005a.526.526 0 00-.126-.052c-.007-.002-.014-.002-.02-.005a.64.64 0 00-.124-.017h-.02a.56.56 0 00-.16.026.588.588 0 00-.13.053l-1.276.742a1.594 1.594 0 01-1.598 0c-.493-.286-.8-.82-.8-1.393V14.65a.563.563 0 00-.018-.14l-.008-.028a.604.604 0 00-.051-.124l-.01-.017a.603.603 0 00-.076-.1l-.014-.015a.596.596 0 00-.109-.084c-.003-.002-.005-.006-.01-.008L5.178 12.65a.587.587 0 00-.591 0l-2.554 1.483a.596.596 0 00-.297.516v2.965c0 .213.113.41.297.516l2.554 1.483.012.004a.618.618 0 00.267.074l.016.002h.007a.55.55 0 00.16-.026.584.584 0 00.129-.053l1.277-.742a1.597 1.597 0 012.398 1.393v1.482c0 .05.007.095.019.14l.007.028c.013.044.03.085.051.125l.01.016c.022.036.047.07.076.1l.014.015c.032.032.069.06.109.084l.01.008 2.554 1.483a.587.587 0 00.593 0l2.554-1.483a.596.596 0 00.296-.515v-2.966a.596.596 0 00-.296-.516h-.002z";

// Droid mark traced from the factory.ai favicon (508x508 viewBox).
static NSString * const kQDPathDroid =
    @"M321.997 150.712C321.401 150.568 320.844 150.299 320.363 149.925C319.883 149.551 319.491 149.08 319.215 148.544C318.938 148.008 318.783 147.42 318.76 146.821C318.738 146.22 318.848 145.624 319.084 145.07C327.226 125.716 330.819 110.23 325.021 103.747C309.666 86.5471 248.085 120.749 228.451 132.333C227.925 132.642 227.337 132.837 226.728 132.903C226.118 132.969 225.501 132.906 224.918 132.719C224.336 132.531 223.801 132.223 223.351 131.815C222.902 131.407 222.548 130.909 222.313 130.356C214.06 111.043 205.384 97.6094 196.589 97.0268C173.279 95.4688 154.491 162.187 148.991 183.932C148.844 184.515 148.57 185.06 148.188 185.528C147.805 185.998 147.323 186.381 146.775 186.651C146.227 186.921 145.626 187.072 145.012 187.094C144.399 187.116 143.788 187.009 143.221 186.778C123.406 178.825 107.545 175.316 100.914 180.98C83.305 195.978 118.315 256.126 130.175 275.304C130.492 275.816 130.692 276.391 130.76 276.987C130.829 277.582 130.765 278.186 130.573 278.755C130.381 279.325 130.065 279.847 129.647 280.286C129.228 280.725 128.718 281.07 128.15 281.298C108.384 289.359 94.6306 297.834 94.0272 306.424C92.439 329.192 160.74 347.544 183.01 352.916C183.605 353.061 184.16 353.33 184.64 353.704C185.118 354.077 185.509 354.548 185.785 355.083C186.061 355.618 186.215 356.205 186.237 356.803C186.26 357.402 186.151 357.998 185.916 358.551C177.773 377.905 174.181 393.398 179.979 399.874C195.334 417.074 256.921 382.877 276.556 371.293C277.081 370.984 277.67 370.789 278.28 370.722C278.889 370.655 279.507 370.717 280.09 370.905C280.673 371.093 281.207 371.402 281.657 371.81C282.106 372.219 282.46 372.717 282.694 373.271C290.947 392.578 299.616 406.012 308.417 406.601C331.728 408.153 350.516 341.44 356.009 319.688C356.157 319.106 356.432 318.562 356.816 318.094C357.2 317.625 357.682 317.243 358.231 316.974C358.779 316.705 359.381 316.554 359.995 316.533C360.608 316.511 361.219 316.619 361.786 316.85C381.601 324.803 397.455 328.304 404.093 322.648C421.702 307.65 386.684 247.495 374.825 228.317C374.51 227.804 374.312 227.229 374.245 226.634C374.177 226.039 374.242 225.436 374.434 224.868C374.626 224.299 374.941 223.777 375.358 223.338C375.775 222.899 376.284 222.552 376.85 222.323C396.623 214.261 410.376 205.786 410.973 197.196C412.568 174.428 344.26 156.078 321.997 150.712ZM295.254 128.885C299.734 136.73 276.646 189 259.474 225.561C259.186 226.172 258.715 226.682 258.121 227.024C257.528 227.365 256.842 227.521 256.155 227.47C255.468 227.419 254.814 227.164 254.28 226.739C253.746 226.314 253.358 225.739 253.169 225.093C246.234 201.322 238.306 173.392 229.824 149.683C229.491 148.752 229.508 147.736 229.871 146.817C230.235 145.897 230.921 145.133 231.808 144.662C252.989 133.363 289.234 118.358 295.254 128.885ZM193.746 135.355C202.589 137.807 224.103 190.714 238.424 228.426C238.664 229.056 238.699 229.742 238.527 230.393C238.354 231.044 237.983 231.627 237.461 232.065C236.939 232.503 236.292 232.775 235.608 232.844C234.923 232.913 234.234 232.775 233.632 232.45C211.501 220.453 185.694 206.159 162.529 195.253C161.622 194.823 160.901 194.093 160.493 193.192C160.085 192.292 160.018 191.279 160.303 190.335C167.12 167.736 181.865 132.069 193.746 135.355ZM126.652 210.04C134.676 205.664 188.197 228.216 225.621 244.989C226.248 245.269 226.771 245.73 227.12 246.31C227.47 246.889 227.629 247.56 227.577 248.23C227.524 248.901 227.264 249.54 226.828 250.062C226.393 250.582 225.805 250.962 225.143 251.147C200.813 257.921 172.211 265.664 147.937 273.949C146.985 274.272 145.946 274.255 145.007 273.9C144.067 273.545 143.286 272.876 142.805 272.011C131.257 251.322 115.867 215.92 126.652 210.04ZM133.275 309.188C135.779 300.551 189.952 279.537 228.562 265.548C229.207 265.315 229.91 265.28 230.576 265.448C231.243 265.617 231.84 265.98 232.288 266.49C232.736 266.999 233.015 267.631 233.085 268.299C233.155 268.968 233.015 269.641 232.682 270.23C220.392 291.846 205.758 317.053 194.592 339.672C194.156 340.561 193.409 341.269 192.486 341.668C191.563 342.068 190.525 342.134 189.557 341.853C166.42 335.235 129.905 320.792 133.275 309.188ZM209.739 374.722C205.252 366.884 228.347 314.608 245.519 278.054C245.806 277.442 246.279 276.931 246.872 276.59C247.465 276.249 248.151 276.093 248.838 276.144C249.525 276.194 250.179 276.45 250.713 276.875C251.247 277.3 251.634 277.874 251.824 278.521C258.759 302.285 266.686 330.222 275.169 353.932C275.499 354.862 275.481 355.877 275.117 356.795C274.752 357.713 274.064 358.475 273.178 358.945C252.004 370.223 215.752 385.256 209.76 374.722H209.739ZM311.247 368.252C302.397 365.807 280.883 312.894 266.562 275.182C266.322 274.55 266.285 273.862 266.458 273.21C266.63 272.559 267.003 271.974 267.526 271.536C268.049 271.097 268.697 270.826 269.382 270.758C270.068 270.69 270.759 270.83 271.361 271.157C293.485 283.154 319.299 297.455 342.457 308.362C343.366 308.789 344.089 309.519 344.497 310.42C344.905 311.321 344.971 312.335 344.683 313.28C337.872 335.912 323.128 371.544 311.247 368.252ZM378.341 293.566C370.31 297.949 316.795 275.391 279.365 258.618C278.738 258.338 278.215 257.877 277.866 257.297C277.516 256.718 277.357 256.047 277.409 255.377C277.461 254.706 277.722 254.067 278.158 253.546C278.593 253.025 279.181 252.646 279.843 252.461C304.18 245.687 332.775 237.943 357.049 229.658C358.003 229.335 359.043 229.353 359.984 229.709C360.925 230.065 361.706 230.737 362.188 231.603C373.729 252.285 389.119 287.693 378.341 293.566ZM371.718 194.419C369.207 203.063 315.041 224.077 276.431 238.066C275.784 238.3 275.08 238.335 274.413 238.167C273.746 237.999 273.148 237.635 272.698 237.124C272.249 236.613 271.972 235.98 271.903 235.31C271.833 234.641 271.975 233.966 272.311 233.377C284.594 211.768 299.228 186.554 310.394 163.935C310.833 163.048 311.58 162.343 312.502 161.945C313.425 161.546 314.462 161.481 315.429 161.76C338.566 168.413 375.081 182.815 371.718 194.419Z";

// Official Amp mark from ampcode.com/logo-light.svg (fitted to 24x24 viewBox).
static NSString * const kQDPathAmp =
    @"M19.845,6.958C21.847,6.958 23.500,8.386 23.500,10.626C23.500,12.986 21.817,14.677 19.641,14.677C18.873,14.677 18.175,14.534 17.601,14.212C17.130,13.948 16.746,13.565 16.477,13.052L15.919,16.944L15.905,17.042H14.780L14.799,16.911L16.219,7.163H17.334L17.216,7.888C17.889,7.275 18.795,6.958 19.845,6.958ZM4.359,6.971C5.126,6.971 5.828,7.114 6.406,7.438C6.879,7.703 7.265,8.087 7.535,8.605L7.723,7.261L7.736,7.163H8.849L7.808,14.387L7.794,14.485H6.681L6.789,13.750C6.122,14.373 5.205,14.690 4.155,14.690C2.153,14.690 0.500,13.262 0.500,11.022C0.500,8.662 2.184,6.971 4.359,6.971ZM10.027,14.388L10.013,14.485H8.900L9.955,7.261L9.969,7.163H11.080L10.027,14.388ZM12.030,14.388L12.016,14.485H10.903L11.958,7.261L11.972,7.163H13.084L12.030,14.388ZM15.087,7.163L14.033,14.388L14.019,14.485H12.906L13.961,7.261L13.975,7.163H15.087ZM4.474,7.941C2.784,7.941 1.649,9.285 1.649,10.971C1.649,11.695 1.878,12.383 2.329,12.887C2.778,13.390 3.456,13.720 4.372,13.720C6.062,13.720 7.198,12.364 7.198,10.677C7.198,9.861 6.914,9.178 6.435,8.700C5.957,8.221 5.278,7.941 4.474,7.941ZM19.628,7.928C17.938,7.928 16.802,9.284 16.802,10.971C16.802,11.787 17.086,12.470 17.564,12.948C18.043,13.426 18.722,13.707 19.526,13.707C21.216,13.707 22.351,12.363 22.351,10.677C22.351,9.953 22.122,9.265 21.671,8.761C21.222,8.258 20.544,7.928 19.628,7.928Z";

/** Icon scale inside the 28pt avatar slot — mirrors QdProviderAvatar. */
static CGFloat QDProviderIconScale(NSString *provider) {
    if ([provider isEqualToString:@"CLAUDE_CODE"]) return 0.76;
    if ([provider isEqualToString:@"GROK"]) return 0.76;
    if ([provider isEqualToString:@"CURSOR"]) return 0.72;
    if ([provider isEqualToString:@"ANTIGRAVITY"]) return 0.74;
    if ([provider isEqualToString:@"DEVIN"]) return 0.74;
    if ([provider isEqualToString:@"DROID"]) return 0.78;
    if ([provider isEqualToString:@"AMP"]) return 0.84;
    return 0.70; // CODEX
}

static NSString *QDProviderPathData(NSString *provider) {
    if ([provider isEqualToString:@"CLAUDE_CODE"]) return kQDPathClaudeCode;
    if ([provider isEqualToString:@"GROK"]) return kQDPathGrok;
    if ([provider isEqualToString:@"CURSOR"]) return kQDPathCursor;
    if ([provider isEqualToString:@"ANTIGRAVITY"]) return kQDPathAntigravity;
    if ([provider isEqualToString:@"DEVIN"]) return kQDPathDevin;
    if ([provider isEqualToString:@"DROID"]) return kQDPathDroid;
    if ([provider isEqualToString:@"AMP"]) return kQDPathAmp;
    return kQDPathCodex;
}

/** Render monochrome vector path to a bitmap, then tint (same pipeline as Compose ColorFilter.tint). */
static NSImage *QDProviderLogoImage(NSString *provider, NSColor *tint, CGFloat pointSize) {
    static NSCache *cache;
    static dispatch_once_t once;
    dispatch_once(&once, ^{ cache = [[NSCache alloc] init]; });

    CGFloat scale = NSScreen.mainScreen.backingScaleFactor ?: 2.0;
    NSInteger px = (NSInteger)ceil(pointSize * scale);
    NSString *key = [NSString stringWithFormat:@"%@|%@|%ld",
                     provider ?: @"CODEX",
                     tint.description ?: @"",
                     (long)px];
    NSImage *cached = [cache objectForKey:key];
    if (cached) return cached;

    NSString *pathData = QDProviderPathData(provider);
    NSInteger viewBox = [provider isEqualToString:@"DROID"] ? 508 : 24;
    NSString *svg = [NSString stringWithFormat:
        @"<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
        @"<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%ld\" height=\"%ld\" viewBox=\"0 0 %ld %ld\">"
        @"<path fill=\"#000000\" fill-rule=\"evenodd\" d=\"%@\"/>"
        @"</svg>",
        (long)px, (long)px, (long)viewBox, (long)viewBox, pathData];

    NSData *svgData = [svg dataUsingEncoding:NSUTF8StringEncoding];
    NSImage *source = [[NSImage alloc] initWithData:svgData];
    if (!source) return nil;
    source.size = NSMakeSize(pointSize, pointSize);

    NSBitmapImageRep *rep = [[NSBitmapImageRep alloc]
        initWithBitmapDataPlanes:NULL
                      pixelsWide:px
                      pixelsHigh:px
                   bitsPerSample:8
                 samplesPerPixel:4
                        hasAlpha:YES
                        isPlanar:NO
                  colorSpaceName:NSCalibratedRGBColorSpace
                     bytesPerRow:0
                    bitsPerPixel:0];

    NSGraphicsContext *ctx = [NSGraphicsContext graphicsContextWithBitmapImageRep:rep];
    [NSGraphicsContext saveGraphicsState];
    [NSGraphicsContext setCurrentContext:ctx];
    ctx.imageInterpolation = NSImageInterpolationHigh;
    [[NSColor clearColor] set];
    NSRectFill(NSMakeRect(0, 0, px, px));
    [source drawInRect:NSMakeRect(0, 0, px, px)
              fromRect:NSZeroRect
             operation:NSCompositingOperationSourceOver
              fraction:1.0
        respectFlipped:YES
                 hints:@{NSImageHintInterpolation: @(NSImageInterpolationHigh)}];
    // Tint: keep glyph alpha, replace RGB with provider accent (Compose ColorFilter.tint).
    [tint set];
    NSRectFillUsingOperation(NSMakeRect(0, 0, px, px), NSCompositingOperationSourceIn);
    [NSGraphicsContext restoreGraphicsState];

    NSImage *image = [[NSImage alloc] initWithSize:NSMakeSize(pointSize, pointSize)];
    [image addRepresentation:rep];
    [cache setObject:image forKey:key];
    return image;
}

#pragma mark - Views

/** Top-left origin container so layout math matches Compose / CSS. */
@interface QDFlippedView : NSView
@end
@implementation QDFlippedView
- (BOOL)isFlipped { return YES; }
@end

@interface QDFillView : QDFlippedView
@property(nonatomic, strong) NSColor *fillColor;
@property(nonatomic, strong) NSColor *borderColor;
@property(nonatomic, assign) CGFloat cornerRadius;
@end

@implementation QDFillView
- (instancetype)initWithFrame:(NSRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        self.wantsLayer = YES;
        _cornerRadius = 0;
        self.autoresizingMask = NSViewNotSizable;
    }
    return self;
}

- (void)updateLayerStyle {
    self.wantsLayer = YES;
    self.layer.backgroundColor = self.fillColor.CGColor;
    self.layer.cornerRadius = self.cornerRadius;
    self.layer.masksToBounds = YES;
    if (self.borderColor) {
        self.layer.borderWidth = 1.0;
        self.layer.borderColor = self.borderColor.CGColor;
    } else {
        self.layer.borderWidth = 0;
    }
}

- (void)setFillColor:(NSColor *)fillColor {
    _fillColor = fillColor;
    [self updateLayerStyle];
}

- (void)setBorderColor:(NSColor *)borderColor {
    _borderColor = borderColor;
    [self updateLayerStyle];
}

- (void)setCornerRadius:(CGFloat)cornerRadius {
    _cornerRadius = cornerRadius;
    [self updateLayerStyle];
}

- (void)viewDidChangeEffectiveAppearance {
    [super viewDidChangeEffectiveAppearance];
    [self updateLayerStyle];
}
@end

/// Dashed rule across the menu-bar panel. Clicks pass through to the account below.
@interface QDTearMarkView : QDFlippedView
@property(nonatomic, strong) NSColor *dashColor;
@end

@implementation QDTearMarkView
- (instancetype)initWithFrame:(NSRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        self.wantsLayer = YES;
        self.layer.backgroundColor = NSColor.clearColor.CGColor;
    }
    return self;
}

- (NSView *)hitTest:(NSPoint)point {
    (void)point;
    return nil;
}

- (void)drawRect:(NSRect)dirtyRect {
    if (!self.dashColor || NSWidth(self.bounds) < 8.0) return;
    CGFloat y = floor(NSMidY(self.bounds)) + 0.5;
    NSBezierPath *rule = [NSBezierPath bezierPath];
    [rule moveToPoint:NSMakePoint(0.0, y)];
    [rule lineToPoint:NSMakePoint(NSWidth(self.bounds), y)];
    rule.lineWidth = 1.0;
    rule.lineCapStyle = NSLineCapStyleRound;
    CGFloat pattern[] = {3.0, 3.5};
    [rule setLineDash:pattern count:2 phase:1.5];
    [self.dashColor setStroke];
    [rule stroke];
}
@end

@interface QDProgressBar : NSView
@property(nonatomic, assign) CGFloat progress; // 0...1
@property(nonatomic, strong) NSColor *trackColor;
@property(nonatomic, strong) NSColor *fillColor;
@end

@implementation QDProgressBar
- (instancetype)initWithFrame:(NSRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        self.wantsLayer = YES;
        _progress = 0;
    }
    return self;
}

- (BOOL)isFlipped { return YES; }

- (void)drawRect:(NSRect)dirtyRect {
    NSRect bounds = self.bounds;
    CGFloat radius = bounds.size.height / 2.0;
    NSBezierPath *track = [NSBezierPath bezierPathWithRoundedRect:bounds xRadius:radius yRadius:radius];
    [self.trackColor setFill];
    [track fill];

    CGFloat p = MAX(0.0, MIN(1.0, self.progress));
    if (p <= 0.0) return;

    CGFloat minWidth = bounds.size.height;
    CGFloat width = MAX(minWidth, bounds.size.width * p);
    width = MIN(width, bounds.size.width);
    NSRect fillRect = NSMakeRect(0, 0, width, bounds.size.height);
    NSBezierPath *fill = [NSBezierPath bezierPathWithRoundedRect:fillRect xRadius:radius yRadius:radius];
    [self.fillColor setFill];
    [fill fill];
}
@end

/// Fades a color by scaling its alpha, so a clear fill stays clear. Setting the alpha instead
/// turns clearColor (black at zero alpha) into a gray disc.
static NSColor *QDFaded(NSColor *color, CGFloat factor) {
    return color ? [color colorWithAlphaComponent:color.alphaComponent * factor] : nil;
}

/// Compose's FastOutSlowInEasing, the curve behind QdTheme's color and indicator tweens.
static CAMediaTimingFunction *QDStandardEasing(void) {
    return [CAMediaTimingFunction functionWithControlPoints:0.4f :0.0f :0.2f :1.0f];
}

/// Quadratic ease-out: leaves at the speed it starts with and slows evenly to rest.
static CAMediaTimingFunction *QDDecelerateEasing(void) {
    return [CAMediaTimingFunction functionWithControlPoints:1.0f / 3.0f :2.0f / 3.0f :2.0f / 3.0f :1.0f];
}

/// Sets a color property on a layer, fading from the color on screen when duration > 0.
static void QDSetLayerColor(CALayer *layer, NSString *key, NSColor *color, CFTimeInterval duration) {
    id target = (__bridge id)(color ?: [NSColor clearColor]).CGColor;
    if (duration > 0.0) {
        CALayer *shown = layer.presentationLayer ?: layer;
        id current = [shown valueForKey:key] ?: (__bridge id)[NSColor clearColor].CGColor;
        if (!CGColorEqualToColor((__bridge CGColorRef)current, (__bridge CGColorRef)target)) {
            CABasicAnimation *fade = [CABasicAnimation animationWithKeyPath:key];
            fade.fromValue = current;
            fade.toValue = target;
            fade.duration = duration;
            fade.timingFunction = QDStandardEasing();
            [layer addAnimation:fade forKey:key];
        }
    } else {
        [layer removeAnimationForKey:key];
    }
    [CATransaction begin];
    [CATransaction setDisableActions:YES];
    [layer setValue:target forKey:key];
    [CATransaction commit];
}

/// The short clockwise arc of radius r from `from` to `to` where y grows downward (SVG `a r r 0 0 1`).
static void QDAddClockwiseArc(CGMutablePathRef path, const CGAffineTransform *transform,
                              CGPoint from, CGPoint to, CGFloat r) {
    CGFloat hx = (from.x - to.x) / 2.0;
    CGFloat hy = (from.y - to.y) / 2.0;
    CGFloat half = hx * hx + hy * hy;
    CGFloat k = sqrt(MAX(0.0, (r * r - half) / half));
    CGFloat cx = (from.x + to.x) / 2.0 + k * hy;
    CGFloat cy = (from.y + to.y) / 2.0 - k * hx;
    // Angles grow clockwise on screen where y runs down, which Quartz calls counterclockwise.
    CGPathAddArc(path, transform, cx, cy, r,
                 atan2(from.y - cy, from.x - cx), atan2(to.y - cy, to.x - cx), false);
}

/// Lucide refresh-cw (the main window's QdRefreshIcon) drawn `size` points wide. Both arrows circle
/// the center, so the glyph turns in place. `flipped` tells whether the target space's y runs down.
static CGPathRef QDCreateRefreshGlyphPath(CGFloat size, BOOL flipped) {
    CGFloat s = size / 24.0;
    CGAffineTransform t = flipped
        ? CGAffineTransformMakeScale(s, s)
        : CGAffineTransformMake(s, 0.0, 0.0, -s, 0.0, size);
    CGMutablePathRef path = CGPathCreateMutable();
    CGPathMoveToPoint(path, &t, 3.0, 12.0);
    QDAddClockwiseArc(path, &t, CGPointMake(3.0, 12.0), CGPointMake(12.0, 3.0), 9.0);
    QDAddClockwiseArc(path, &t, CGPointMake(12.0, 3.0), CGPointMake(18.74, 5.74), 9.75);
    CGPathAddLineToPoint(path, &t, 21.0, 8.0);
    CGPathMoveToPoint(path, &t, 21.0, 3.0);
    CGPathAddLineToPoint(path, &t, 21.0, 8.0);
    CGPathAddLineToPoint(path, &t, 16.0, 8.0);
    CGPathMoveToPoint(path, &t, 21.0, 12.0);
    QDAddClockwiseArc(path, &t, CGPointMake(21.0, 12.0), CGPointMake(12.0, 21.0), 9.0);
    QDAddClockwiseArc(path, &t, CGPointMake(12.0, 21.0), CGPointMake(5.26, 18.26), 9.75);
    CGPathAddLineToPoint(path, &t, 3.0, 16.0);
    CGPathMoveToPoint(path, &t, 8.0, 16.0);
    CGPathAddLineToPoint(path, &t, 3.0, 16.0);
    CGPathAddLineToPoint(path, &t, 3.0, 21.0);
    return path;
}

static CFTimeInterval QDSpinPhase(CFTimeInterval startedAt, CFTimeInterval at) {
    return fmod(MAX(0.0, at - startedAt), QDMotionSpinner);
}

/// Spin time from where a spin stopped to the next upright pose. The glyph looks the same after
/// half a turn, so that is never more than half a turn away.
static CFTimeInterval QDSpinTimeToUpright(CFTimeInterval startedAt, CFTimeInterval stoppedAt) {
    CFTimeInterval half = QDMotionSpinner / 2.0;
    return half - fmod(QDSpinPhase(startedAt, stoppedAt), half);
}

/// How long a stopped spin takes to slow evenly to rest upright: twice the spin time to get
/// there. 0 when it stopped just past upright, where snapping back is invisible.
static CFTimeInterval QDSpinSettleDuration(CFTimeInterval startedAt, CFTimeInterval stoppedAt) {
    CFTimeInterval toUpright = QDSpinTimeToUpright(startedAt, stoppedAt);
    return toUpright < QDMotionSpinner / 2.0 * 0.94 ? 2.0 * toUpright : 0.0;
}

typedef NS_ENUM(NSInteger, QDButtonStyle) {
    QDButtonStylePrimary,
    QDButtonStyleSecondary,
    QDButtonStyleGhost,
};

static NSString * const QDSpinAnimationKey = @"qdSpin";

// Plain NSControl — NSButton custom drawing is unreliable inside layer-backed panels.
@interface QDPillButton : NSControl
@property(nonatomic, assign) QDButtonStyle qdStyle;
@property(nonatomic, copy) NSString *title;
@property(nonatomic, strong) NSFont *titleFont;
@property(nonatomic, strong) NSColor *restBg;
@property(nonatomic, strong) NSColor *hoverBg;
@property(nonatomic, strong) NSColor *pressedBg;
@property(nonatomic, strong) NSColor *fgColor;
/// Title or glyph color under the pointer and while pressed. Without one, hover keeps fgColor
/// and a press dims it.
@property(nonatomic, strong) NSColor *hoverFgColor;
@property(nonatomic, strong) NSColor *borderColor;
@property(nonatomic, assign) CGFloat cornerRadius;
/// How long hover and press colors take to change.
@property(nonatomic, assign) CFTimeInterval stateDuration;
@property(nonatomic, assign) BOOL hovering;
@property(nonatomic, assign) BOOL pressed;
@property(nonatomic, copy) NSString *providerIdentifier;
@property(nonatomic, copy) NSString *accountIdentifier;
+ (instancetype)buttonWithTitle:(NSString *)title
                          style:(QDButtonStyle)style
                        palette:(QDPalette)palette
                         target:(id)target
                         action:(SEL)action;
/// A quiet square button with the main window's refresh glyph.
+ (instancetype)refreshButtonWithGlyphSize:(CGFloat)glyphSize
                                   palette:(QDPalette)palette
                                    target:(id)target
                                    action:(SEL)action;
- (void)applyStateAnimated:(BOOL)animated;
/// Spins the glyph clockwise, at the angle reached by a spin that began at `startedAt`.
- (void)spinSince:(CFTimeInterval)startedAt;
/// Slows a spin that ran from `startedAt` to `stoppedAt` to rest at its next upright pose.
/// Returns the seconds of motion left, or 0 when there is none.
- (CFTimeInterval)settleSpinStartedAt:(CFTimeInterval)startedAt stoppedAt:(CFTimeInterval)stoppedAt;
@end

@interface QDPillButton ()
@property(nonatomic, strong) CAShapeLayer *glyphLayer;
@property(nonatomic, assign) CGFloat glyphSize;
@property(nonatomic, assign) BOOL glyphFlipped;
@property(nonatomic, assign) BOOL spinning;
@property(nonatomic, assign) CFTimeInterval spinStartedAt;
/// When the refresh behind a settling glyph ended; 0 unless the glyph is settling.
@property(nonatomic, assign) CFTimeInterval spinStoppedAt;
@end

@implementation QDPillButton
- (instancetype)initWithFrame:(NSRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        self.wantsLayer = YES;
        self.layer.backgroundColor = [NSColor clearColor].CGColor;
        self.layer.opaque = NO;
        self.layerContentsRedrawPolicy = NSViewLayerContentsRedrawOnSetNeedsDisplay;
        _cornerRadius = QDRadiusSm;
        _stateDuration = QDMotionInteractive;
    }
    return self;
}

- (BOOL)isFlipped { return YES; }
- (BOOL)acceptsFirstMouse:(NSEvent *)event { return YES; }
- (BOOL)isOpaque { return NO; }

+ (instancetype)buttonWithTitle:(NSString *)title
                          style:(QDButtonStyle)style
                        palette:(QDPalette)palette
                         target:(id)target
                         action:(SEL)action {
    QDPillButton *button = [[QDPillButton alloc] initWithFrame:NSZeroRect];
    button.title = title ?: @"";
    button.target = target;
    button.action = action;
    button.qdStyle = style;
    button.titleFont = [NSFont systemFontOfSize:12.0 weight:NSFontWeightMedium];

    switch (style) {
        case QDButtonStylePrimary:
            button.restBg = palette.primary;
            button.hoverBg = palette.primaryHover;
            button.pressedBg = palette.primaryPressed;
            button.fgColor = palette.onPrimary;
            button.borderColor = nil;
            break;
        case QDButtonStyleSecondary:
            button.restBg = [NSColor clearColor];
            button.hoverBg = [palette.textPrimary colorWithAlphaComponent:QDHoverInkAlpha];
            button.pressedBg = [palette.textPrimary colorWithAlphaComponent:QDPressedInkAlpha];
            button.fgColor = palette.textSecondary;
            button.borderColor = nil;
            break;
        case QDButtonStyleGhost:
            button.restBg = [NSColor clearColor];
            button.hoverBg = [palette.textPrimary colorWithAlphaComponent:QDHoverInkAlpha];
            button.pressedBg = [palette.textPrimary colorWithAlphaComponent:QDPressedInkAlpha];
            button.fgColor = palette.textTertiary;
            button.borderColor = nil;
            break;
    }
    return button;
}

+ (instancetype)refreshButtonWithGlyphSize:(CGFloat)glyphSize
                                   palette:(QDPalette)palette
                                    target:(id)target
                                    action:(SEL)action {
    QDPillButton *button = [[QDPillButton alloc] initWithFrame:NSZeroRect];
    button.target = target;
    button.action = action;
    button.qdStyle = QDButtonStyleGhost;
    button.title = @"";
    button.restBg = [NSColor clearColor];
    button.hoverBg = [palette.textPrimary colorWithAlphaComponent:QDHoverInkAlpha];
    button.pressedBg = [palette.textPrimary colorWithAlphaComponent:QDPressedInkAlpha];
    button.fgColor = palette.textSecondary;
    button.hoverFgColor = palette.textPrimary;
    button.borderColor = nil;
    button.stateDuration = QDMotionFast;

    CAShapeLayer *glyph = [CAShapeLayer layer];
    glyph.fillColor = NULL;
    glyph.lineWidth = 2.0 * glyphSize / 24.0;  // Lucide strokes 2 units of its 24-unit grid.
    glyph.lineCap = kCALineCapRound;
    glyph.lineJoin = kCALineJoinRound;
    glyph.bounds = CGRectMake(0.0, 0.0, glyphSize, glyphSize);
    // Only the explicit fades and turns below may move or recolor the glyph.
    glyph.actions = @{
        @"bounds": [NSNull null],
        @"position": [NSNull null],
        @"path": [NSNull null],
        @"strokeColor": [NSNull null],
        @"contentsScale": [NSNull null],
        @"transform": [NSNull null],
    };
    [button.layer addSublayer:glyph];
    button.glyphLayer = glyph;
    button.glyphSize = glyphSize;
    [button layoutGlyph];
    [button applyStateAnimated:NO];
    return button;
}

- (void)setEnabled:(BOOL)enabled {
    [super setEnabled:enabled];
    [self applyStateAnimated:NO];
}

- (NSColor *)currentBackground {
    NSColor *rest = self.restBg ?: [NSColor clearColor];
    if (!self.enabled) return QDFaded(rest, 0.5);
    if (self.pressed) return self.pressedBg ?: rest;
    if (self.hovering) return self.hoverBg ?: rest;
    return rest;
}

- (NSColor *)currentForeground {
    NSColor *fg = self.fgColor ?: [NSColor labelColor];
    // A spinning refresh is working, not unavailable, so it keeps its full color.
    if (self.spinning) return fg;
    if (!self.enabled) return QDFaded(fg, 0.55);
    if (self.pressed) return self.hoverFgColor ?: QDFaded(fg, 0.7);
    if (self.hovering) return self.hoverFgColor ?: fg;
    return fg;
}

- (void)applyStateAnimated:(BOOL)animated {
    CFTimeInterval duration = animated && self.window ? self.stateDuration : 0.0;
    [CATransaction begin];
    [CATransaction setDisableActions:YES];
    self.layer.cornerRadius = self.cornerRadius;
    self.layer.borderWidth = self.borderColor ? 1.0 : 0.0;
    self.layer.borderColor = self.borderColor.CGColor;
    [CATransaction commit];
    QDSetLayerColor(self.layer, @"backgroundColor", [self currentBackground], duration);
    if (self.glyphLayer) {
        QDSetLayerColor(self.glyphLayer, @"strokeColor", [self currentForeground], duration);
    }
    if (self.title.length > 0) {
        [self setNeedsDisplay:YES];
    }
}

- (void)setFrameSize:(NSSize)newSize {
    [super setFrameSize:newSize];
    [self layoutGlyph];
}

- (void)viewDidMoveToWindow {
    [super viewDidMoveToWindow];
    if (!self.window) return;
    // Rebuilds put a new button under a resting pointer; show it hovered before the pointer moves.
    NSPoint local = [self convertPoint:[self.window mouseLocationOutsideOfEventStream] fromView:nil];
    self.hovering = NSPointInRect(local, self.bounds);
    [self layoutGlyph];
    [self applyStateAnimated:NO];
}

- (void)viewDidChangeBackingProperties {
    [super viewDidChangeBackingProperties];
    [self layoutGlyph];
}

- (void)viewWillDraw {
    [super viewWillDraw];
    [self layoutGlyph];
}

- (void)layoutGlyph {
    CAShapeLayer *glyph = self.glyphLayer;
    if (!glyph) return;
    [CATransaction begin];
    [CATransaction setDisableActions:YES];
    glyph.position = CGPointMake(NSMidX(self.bounds), NSMidY(self.bounds));
    glyph.contentsScale = self.window.backingScaleFactor ?: (NSScreen.mainScreen.backingScaleFactor ?: 2.0);
    // AppKit flips a view's layer where its flippedness differs from its superview's, so whether
    // y runs down here depends on where the button sits. Draw and turn the arrows to match.
    BOOL flipped = glyph.contentsAreFlipped;
    if (!glyph.path || flipped != self.glyphFlipped) {
        self.glyphFlipped = flipped;
        CGPathRef path = QDCreateRefreshGlyphPath(self.glyphSize, flipped);
        glyph.path = path;
        CGPathRelease(path);
        [self installSpinAnimation];
    }
    [CATransaction commit];
}

- (void)spinSince:(CFTimeInterval)startedAt {
    self.spinning = YES;
    self.spinStartedAt = startedAt;
    self.spinStoppedAt = 0.0;
    [self installSpinAnimation];
    [self applyStateAnimated:NO];
}

- (CFTimeInterval)settleSpinStartedAt:(CFTimeInterval)startedAt stoppedAt:(CFTimeInterval)stoppedAt {
    self.spinning = NO;
    self.spinStartedAt = startedAt;
    self.spinStoppedAt = stoppedAt;
    CFTimeInterval left = stoppedAt + QDSpinSettleDuration(startedAt, stoppedAt) - CACurrentMediaTime();
    if (left <= 0.0) {
        self.spinStoppedAt = 0.0;
        left = 0.0;
    }
    [self installSpinAnimation];
    [self applyStateAnimated:NO];
    return left;
}

- (void)installSpinAnimation {
    CAShapeLayer *glyph = self.glyphLayer;
    if (!glyph) return;
    [glyph removeAnimationForKey:QDSpinAnimationKey];
    if (!self.spinning && self.spinStoppedAt <= 0.0) return;

    CFTimeInterval now = CACurrentMediaTime();
    CFTimeInterval localNow = [glyph convertTime:now fromLayer:nil];
    // A positive turn runs clockwise only where y grows downward.
    CGFloat turn = (self.glyphFlipped ? 2.0 : -2.0) * M_PI;
    CABasicAnimation *rotation = [CABasicAnimation animationWithKeyPath:@"transform.rotation.z"];
    if (self.spinning) {
        rotation.fromValue = @0.0;
        rotation.toValue = @(turn);
        rotation.duration = QDMotionSpinner;
        rotation.repeatCount = HUGE_VALF;
        rotation.removedOnCompletion = NO;
        // Begun in the past, so a rebuilt panel continues the turn instead of restarting it.
        rotation.beginTime = localNow - MAX(0.0, now - self.spinStartedAt);
    } else {
        CFTimeInterval phase = QDSpinPhase(self.spinStartedAt, self.spinStoppedAt);
        CFTimeInterval toUpright = QDSpinTimeToUpright(self.spinStartedAt, self.spinStoppedAt);
        rotation.fromValue = @(turn * phase / QDMotionSpinner);
        rotation.toValue = @(turn * (phase + toUpright) / QDMotionSpinner);
        rotation.duration = QDSpinSettleDuration(self.spinStartedAt, self.spinStoppedAt);
        // An even slowdown over twice the spin's time starts at the spin's speed, so there is no jolt.
        rotation.timingFunction = QDDecelerateEasing();
        rotation.beginTime = localNow - MAX(0.0, now - self.spinStoppedAt);
    }
    [glyph addAnimation:rotation forKey:QDSpinAnimationKey];
}

- (void)updateTrackingAreas {
    [super updateTrackingAreas];
    for (NSTrackingArea *area in self.trackingAreas) {
        [self removeTrackingArea:area];
    }
    NSTrackingArea *area = [[NSTrackingArea alloc] initWithRect:self.bounds
                                                        options:(NSTrackingMouseEnteredAndExited | NSTrackingActiveAlways | NSTrackingInVisibleRect)
                                                          owner:self
                                                       userInfo:nil];
    [self addTrackingArea:area];
}

- (void)mouseEntered:(NSEvent *)event {
    self.hovering = YES;
    [self applyStateAnimated:YES];
}

- (void)mouseExited:(NSEvent *)event {
    self.hovering = NO;
    self.pressed = NO;
    [self applyStateAnimated:YES];
}

- (void)mouseDown:(NSEvent *)event {
    if (!self.enabled) return;
    self.pressed = YES;
    [self applyStateAnimated:YES];
}

- (void)mouseDragged:(NSEvent *)event {
    if (!self.enabled) return;
    NSPoint loc = [self convertPoint:event.locationInWindow fromView:nil];
    BOOL inside = NSPointInRect(loc, self.bounds);
    if (self.pressed != inside) {
        self.pressed = inside;
        [self applyStateAnimated:YES];
    }
}

- (void)mouseUp:(NSEvent *)event {
    if (!self.enabled) return;
    BOOL wasPressed = self.pressed;
    self.pressed = NO;
    [self applyStateAnimated:YES];
    NSPoint loc = [self convertPoint:event.locationInWindow fromView:nil];
    if (wasPressed && NSPointInRect(loc, self.bounds) && self.target && self.action) {
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Warc-performSelector-leaks"
        [self.target performSelector:self.action withObject:self];
#pragma clang diagnostic pop
    }
}

// The fill is the layer's background, so state changes can fade; only the title is drawn here.
- (void)drawRect:(NSRect)dirtyRect {
    if (self.title.length == 0) return;
    NSFont *font = self.titleFont ?: [NSFont systemFontOfSize:12.0 weight:NSFontWeightMedium];
    NSDictionary *attrs = @{
        NSFontAttributeName: font,
        NSForegroundColorAttributeName: [self currentForeground],
    };
    NSAttributedString *attr = [[NSAttributedString alloc] initWithString:self.title attributes:attrs];
    NSSize textSize = [attr size];
    NSPoint textOrigin = NSMakePoint(NSMidX(self.bounds) - textSize.width / 2.0,
                                     NSMidY(self.bounds) - textSize.height / 2.0);
    [attr drawAtPoint:textOrigin];
}
@end

@interface QDAccountCardView : QDFillView
@property(nonatomic, strong) QDPillButton *refreshButton;
@property(nonatomic, assign) BOOL accountBusy;
@property(nonatomic, assign) BOOL refreshable;
@property(nonatomic, assign) BOOL hovering;
/// Keeps the refresh button up while its glyph settles after a refresh.
@property(nonatomic, assign) BOOL refreshHeld;
/// Opens or closes a folded account. Clicks on its labels reach here through the responder
/// chain; the refresh button keeps its own.
@property(nonatomic, copy) void (^onToggle)(void);
- (void)syncRefreshVisibility;
- (void)holdRefreshFor:(CFTimeInterval)seconds;
@end

@implementation QDAccountCardView
- (void)mouseUp:(NSEvent *)event {
    NSPoint local = [self convertPoint:event.locationInWindow fromView:nil];
    if (self.onToggle && NSPointInRect(local, self.bounds)) {
        self.onToggle();
        return;
    }
    [super mouseUp:event];
}

- (void)updateTrackingAreas {
    [super updateTrackingAreas];
    for (NSTrackingArea *area in self.trackingAreas) {
        [self removeTrackingArea:area];
    }
    NSTrackingArea *area = [[NSTrackingArea alloc] initWithRect:self.bounds
                                                        options:(NSTrackingMouseEnteredAndExited | NSTrackingActiveAlways | NSTrackingInVisibleRect)
                                                          owner:self
                                                       userInfo:nil];
    [self addTrackingArea:area];
    [self syncHoverFromMouse];
}

- (void)viewDidMoveToWindow {
    [super viewDidMoveToWindow];
    [self syncHoverFromMouse];
}

- (void)mouseEntered:(NSEvent *)event {
    self.hovering = YES;
    [self syncRefreshVisibility];
}

- (void)mouseExited:(NSEvent *)event {
    NSPoint local = [self convertPoint:event.locationInWindow fromView:nil];
    if (NSPointInRect(local, self.bounds)) {
        return;
    }
    self.hovering = NO;
    [self syncRefreshVisibility];
}

- (void)syncHoverFromMouse {
    if (!self.window) {
        [self syncRefreshVisibility];
        return;
    }
    NSPoint windowPoint = [self.window mouseLocationOutsideOfEventStream];
    NSPoint local = [self convertPoint:windowPoint fromView:nil];
    self.hovering = NSPointInRect(local, self.bounds);
    [self syncRefreshVisibility];
}

- (void)syncRefreshVisibility {
    BOOL show = self.refreshable && (self.hovering || self.accountBusy || self.refreshHeld);
    self.refreshButton.hidden = !show;
    self.refreshButton.enabled = self.refreshable && !self.accountBusy;
}

- (void)holdRefreshFor:(CFTimeInterval)seconds {
    if (seconds <= 0.0) return;
    self.refreshHeld = YES;
    [self syncRefreshVisibility];
    __weak QDAccountCardView *weakSelf = self;
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(seconds * NSEC_PER_SEC)),
                   dispatch_get_main_queue(), ^{
        QDAccountCardView *card = weakSelf;
        card.refreshHeld = NO;
        [card syncRefreshVisibility];
    });
}
@end

/// Scrolls the provider filters sideways and fades each end that has filters past it, so a strip
/// cut off at the panel's edge reads as one that continues.
@interface QDFilterScrollView : NSScrollView
- (void)updateFades;
@end

@implementation QDFilterScrollView
- (instancetype)initWithFrame:(NSRect)frame {
    self = [super initWithFrame:frame];
    if (self) {
        self.drawsBackground = NO;
        self.automaticallyAdjustsContentInsets = NO;
        self.verticalScrollElasticity = NSScrollElasticityNone;
        self.wantsLayer = YES;
        // A mask rather than a painted gradient, so the filters fade into whatever is behind them.
        CAGradientLayer *mask = [CAGradientLayer layer];
        mask.startPoint = CGPointMake(0, 0.5);
        mask.endPoint = CGPointMake(1, 0.5);
        self.layer.mask = mask;
    }
    return self;
}

- (void)reflectScrolledClipView:(NSClipView *)clipView {
    [super reflectScrolledClipView:clipView];
    [self updateFades];
}

- (void)updateFades {
    CAGradientLayer *mask = (CAGradientLayer *)self.layer.mask;
    CGFloat width = NSWidth(self.bounds);
    if (!mask || width <= QDFilterFadeWidth * 2.0) return;
    NSRect visible = self.contentView.bounds;
    // Each fade deepens over its first fade-width of hidden filters instead of popping in.
    CGFloat before = MIN(MAX(NSMinX(visible) / QDFilterFadeWidth, 0.0), 1.0);
    CGFloat after = MIN(MAX((NSWidth(self.documentView.frame) - NSMaxX(visible)) / QDFilterFadeWidth, 0.0), 1.0);
    [CATransaction begin];
    [CATransaction setDisableActions:YES];
    mask.frame = self.layer.bounds;
    mask.colors = @[
        (__bridge id)[NSColor colorWithWhite:0 alpha:1.0 - before].CGColor,
        (__bridge id)NSColor.blackColor.CGColor,
        (__bridge id)NSColor.blackColor.CGColor,
        (__bridge id)[NSColor colorWithWhite:0 alpha:1.0 - after].CGColor,
    ];
    mask.locations = @[@0.0, @(QDFilterFadeWidth / width), @(1.0 - QDFilterFadeWidth / width), @1.0];
    [CATransaction commit];
}
@end

#pragma mark - Controller

/// A refresh glyph that is spinning, or settling after its refresh ended.
@interface QDSpinSession : NSObject
@property(nonatomic, assign) CFTimeInterval startedAt;
/// 0 while the refresh is still running.
@property(nonatomic, assign) CFTimeInterval stoppedAt;
@end

@implementation QDSpinSession
@end

@interface QDStatusBarController : NSObject
@property(nonatomic, strong) NSStatusItem *statusItem;
@property(nonatomic, strong) NSPanel *panel;
@property(nonatomic, copy) NSDictionary *state;
@property(nonatomic, assign) NSSize panelSize;
@property(nonatomic, strong) id localEventMonitor;
@property(nonatomic, strong) id globalEventMonitor;
@property(nonatomic, strong) id resignActiveObserver;
@property(nonatomic, strong) id becomeActiveObserver;
@property(nonatomic, strong) id windowBecomeKeyObserver;
@property(nonatomic, assign) QDActionCallback onRefresh;
@property(nonatomic, assign) QDActionCallback onShow;
@property(nonatomic, assign) QDActionCallback onOpenHide;
@property(nonatomic, assign) QDActionCallback onQuit;
@property(nonatomic, assign) QDProviderCallback onSelectProvider;
@property(nonatomic, assign) QDAccountCallback onRefreshAccount;
@property(nonatomic, strong) QDFillView *providerIndicator;
@property(nonatomic, assign) NSUInteger providerSelectionGeneration;
@property(nonatomic, copy) NSString *pendingProviderSelection;
/// Accounts opened by hand in a layout that folds them, kept while the app runs.
@property(nonatomic, strong) NSMutableSet<NSString *> *expandedAccounts;
@property(nonatomic, weak) NSScrollView *accountsScroll;
@property(nonatomic, weak) NSScrollView *providerScroll;
/// Refresh glyphs in motion on the open panel, by account id or QDHeaderRefreshKey, so a rebuild
/// continues each turn instead of restarting it.
@property(nonatomic, strong) NSMutableDictionary<NSString *, QDSpinSession *> *spinSessions;
/// The sessions the rebuild in progress keeps.
@property(nonatomic, strong) NSMutableDictionary<NSString *, QDSpinSession *> *builtSpinSessions;
@end

@implementation QDStatusBarController

- (instancetype)initWithRefresh:(QDActionCallback)refresh
                           show:(QDActionCallback)show
                       openHide:(QDActionCallback)openHide
                           quit:(QDActionCallback)quit
                 selectProvider:(QDProviderCallback)selectProvider
                 refreshAccount:(QDAccountCallback)refreshAccount {
    self = [super init];
    if (!self) return nil;

    _onRefresh = refresh;
    _onShow = show;
    _onOpenHide = openHide;
    _onQuit = quit;
    _onSelectProvider = selectProvider;
    _onRefreshAccount = refreshAccount;
    _state = @{};
    _expandedAccounts = [NSMutableSet set];
    _spinSessions = [NSMutableDictionary dictionary];
    _panelSize = NSMakeSize(QDPanelWidth, 200.0);

    _statusItem = [[NSStatusBar systemStatusBar] statusItemWithLength:NSSquareStatusItemLength];
    NSStatusBarButton *button = _statusItem.button;
    button.title = @"";
    button.image = QDMenuBarMoonImage();
    button.imageScaling = NSImageScaleProportionallyDown;
    button.target = self;
    button.action = @selector(togglePanel:);
    button.toolTip = @"QuotaDog";

    // NSPanel instead of NSPopover: popover keeps re-stretching content to a stale max height,
    // which produced the huge empty footer band. Panel contentSize is fully under our control.
    _panel = [[NSPanel alloc] initWithContentRect:NSMakeRect(0, 0, QDPanelWidth, 200)
                                        styleMask:(NSWindowStyleMaskBorderless | NSWindowStyleMaskNonactivatingPanel)
                                          backing:NSBackingStoreBuffered
                                            defer:NO];
    _panel.opaque = NO;
    _panel.backgroundColor = NSColor.clearColor;
    _panel.hasShadow = YES;
    _panel.level = NSPopUpMenuWindowLevel;
    _panel.hidesOnDeactivate = NO;
    _panel.movableByWindowBackground = NO;
    _panel.collectionBehavior =
        NSWindowCollectionBehaviorCanJoinAllSpaces |
        NSWindowCollectionBehaviorFullScreenAuxiliary |
        NSWindowCollectionBehaviorIgnoresCycle;
#if QD_DEBUG_LAYOUT
    QDLog(@"init build=%@ panel=%p", QDStatusBarBuildId, _panel);
#endif
    return self;
}

- (void)dealloc {
    [self stopDismissMonitoring];
    [_panel orderOut:nil];
    if (_statusItem) {
        [[NSStatusBar systemStatusBar] removeStatusItem:_statusItem];
    }
}

- (BOOL)isPanelVisible {
    return self.panel.isVisible;
}

- (void)updateWithJSONString:(NSString *)jsonString {
    NSData *data = [jsonString dataUsingEncoding:NSUTF8StringEncoding];
    NSDictionary *decoded = nil;
    if (data) {
        id value = [NSJSONSerialization JSONObjectWithData:data options:0 error:nil];
        if ([value isKindOfClass:[NSDictionary class]]) {
            decoded = (NSDictionary *)value;
        }
    }
    if (self.pendingProviderSelection && decoded) {
        NSString *decodedSelection = [self stringIn:decoded key:@"selectedProvider" fallback:@""];
        NSArray *decodedFilters = [decoded[@"providerFilters"] isKindOfClass:[NSArray class]]
            ? decoded[@"providerFilters"]
            : @[];
        BOOL pendingStillAvailable = self.pendingProviderSelection.length == 0;
        for (id value in decodedFilters) {
            NSDictionary *filter = [value isKindOfClass:[NSDictionary class]] ? value : @{};
            NSString *identifier = [self stringIn:filter key:@"id" fallback:@""];
            if ([identifier isEqualToString:self.pendingProviderSelection]) {
                pendingStillAvailable = YES;
                break;
            }
        }
        if (!pendingStillAvailable || [decodedSelection isEqualToString:self.pendingProviderSelection]) {
            self.pendingProviderSelection = nil;
            self.state = decoded;
        } else {
            NSMutableDictionary *updatedState = [decoded mutableCopy];
            updatedState[@"selectedProvider"] = self.pendingProviderSelection;
            self.state = updatedState;
        }
    } else {
        self.state = decoded ?: @{};
    }
    NSString *tooltip = [self stringForKey:@"tooltip" fallback:@"QuotaDog"];
    self.statusItem.button.toolTip = tooltip;
    if ([self isPanelVisible]) {
        [self rebuildPanelContent];
        [self demoteApplicationWindowsKeepingPanelFront];
    }
}

- (void)togglePanel:(id)sender {
    if ([self isPanelVisible]) {
        [self closePanel:sender];
        return;
    }

    [self rebuildPanelContent];
    [self positionPanelUnderStatusItem];
    [self.panel orderFrontRegardless];
    [self demoteApplicationWindowsKeepingPanelFront];
    [self startDismissMonitoring];
    if (self.onShow) self.onShow();
}

- (void)positionPanelUnderStatusItem {
    NSStatusBarButton *button = self.statusItem.button;
    NSRect buttonScreenRect = NSZeroRect;
    if (button.window) {
        buttonScreenRect = [button.window convertRectToScreen:[button convertRect:button.bounds toView:nil]];
    }

    NSPoint mouse = [NSEvent mouseLocation];
    NSScreen *mouseScreen = [self screenContainingPoint:mouse];
    NSScreen *buttonScreen = button.window.screen;
    BOOL buttonLooksValid = buttonScreenRect.size.width > 0.5 && buttonScreenRect.size.height > 0.5;
    BOOL sameScreen = !mouseScreen || !buttonScreen || mouseScreen == buttonScreen;

    NSRect anchorScreenRect = buttonScreenRect;
    if (!buttonLooksValid || !sameScreen) {
        CGFloat width = MAX(buttonScreenRect.size.width, 22.0);
        CGFloat height = MAX(buttonScreenRect.size.height, [NSStatusBar systemStatusBar].thickness);
        NSScreen *screen = mouseScreen ?: buttonScreen ?: NSScreen.mainScreen;
        CGFloat menuBarMinY = screen ? NSMaxY(screen.visibleFrame) : mouse.y;
        anchorScreenRect = NSMakeRect(mouse.x - width / 2.0, menuBarMinY, width, height);
    }

    NSSize size = self.panelSize;
    CGFloat x = NSMidX(anchorScreenRect) - size.width / 2.0;
    CGFloat y = NSMinY(anchorScreenRect) - size.height - 6.0;
    NSScreen *screen = [self screenContainingPoint:NSMakePoint(NSMidX(anchorScreenRect), NSMinY(anchorScreenRect))]
        ?: NSScreen.mainScreen;
    if (screen) {
        NSRect visible = screen.visibleFrame;
        x = MIN(MAX(x, NSMinX(visible) + 8.0), NSMaxX(visible) - size.width - 8.0);
        if (y < NSMinY(visible) + 8.0) {
            y = NSMaxY(anchorScreenRect) + 6.0; // flip below → above if needed
        }
    }
    [self.panel setFrame:NSMakeRect(x, y, size.width, size.height) display:YES];
}

- (NSScreen *)screenContainingPoint:(NSPoint)point {
    for (NSScreen *screen in NSScreen.screens) {
        if (NSPointInRect(point, screen.frame)) {
            return screen;
        }
    }
    return nil;
}

- (void)configurePanelAppearance:(BOOL)darkTheme {
    self.panel.appearance = darkTheme
        ? [NSAppearance appearanceNamed:NSAppearanceNameDarkAqua]
        : [NSAppearance appearanceNamed:NSAppearanceNameAqua];
}

- (void)demoteApplicationWindowsKeepingPanelFront {
    for (NSWindow *window in NSApp.windows) {
        if (window == self.panel) continue;
        if (window == self.statusItem.button.window) continue;
        if (!window.isVisible) continue;
        if (window.level >= NSStatusWindowLevel) continue;
        [window orderBack:nil];
    }
    [self.panel orderFrontRegardless];
}

- (void)refreshClicked:(id)sender {
    if (self.onRefresh) self.onRefresh();
}

- (void)accountRefreshClicked:(QDPillButton *)sender {
    NSString *key = sender.accountIdentifier ?: @"";
    if (key.length == 0 || !self.onRefreshAccount) return;
    self.onRefreshAccount(key.UTF8String);
}

- (void)toggleAccountFold:(NSString *)identifier {
    if (identifier.length == 0) return;
    if ([self.expandedAccounts containsObject:identifier]) {
        [self.expandedAccounts removeObject:identifier];
    } else {
        [self.expandedAccounts addObject:identifier];
    }
    [self rebuildPanelContent];
}

- (void)providerFilterClicked:(QDPillButton *)sender {
    NSString *provider = sender.providerIdentifier ?: @"";
    NSString *selected = [self stringForKey:@"selectedProvider" fallback:@""];
    if ([provider isEqualToString:selected]) return;

    NSMutableDictionary *updatedState = [self.state mutableCopy];
    updatedState[@"selectedProvider"] = provider;
    self.state = updatedState;
    self.pendingProviderSelection = provider;

    QDPalette palette = QDPaletteForDark(QDResolveDarkTheme(self.state));
    for (NSView *view in sender.superview.subviews) {
        if (![view isKindOfClass:[QDPillButton class]]) continue;
        QDPillButton *button = (QDPillButton *)view;
        BOOL active = [button.providerIdentifier isEqualToString:provider];
        button.fgColor = active ? palette.textPrimary : palette.textSecondary;
        [button setNeedsDisplay:YES];
    }
    [sender scrollRectToVisible:NSInsetRect(sender.bounds, -QDSwitcherInset, 0)];

    self.providerSelectionGeneration += 1;
    NSUInteger generation = self.providerSelectionGeneration;
    [NSAnimationContext runAnimationGroup:^(NSAnimationContext *context) {
        context.duration = QDMotionNormal;
        context.timingFunction = QDStandardEasing();
        self.providerIndicator.animator.frame = sender.frame;
    } completionHandler:^{
        if (generation != self.providerSelectionGeneration || !self.onSelectProvider) return;
        self.onSelectProvider(provider.UTF8String);
    }];
}

- (void)openHideClicked:(id)sender {
    [self closePanel:sender];
    if (self.onOpenHide) self.onOpenHide();
    // Explicit Open app: activate and raise main windows (tray panel itself avoids this).
    dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(50 * NSEC_PER_MSEC)),
                   dispatch_get_main_queue(), ^{
        [NSApp activateIgnoringOtherApps:YES];
        for (NSWindow *window in NSApp.windows) {
            if (window == self.panel) continue;
            if (window == self.statusItem.button.window) continue;
            if (!window.isVisible) continue;
            if (window.level >= NSStatusWindowLevel) continue;
            [window makeKeyAndOrderFront:nil];
        }
    });
}

- (void)quitClicked:(id)sender {
    [self closePanel:sender];
    if (self.onQuit) self.onQuit();
}

- (void)closePanel:(id)sender {
    [self.panel orderOut:sender];
    [self stopDismissMonitoring];
    // A reopened panel starts its spinners upright.
    [self.spinSessions removeAllObjects];
}

- (void)startDismissMonitoring {
    if (self.localEventMonitor || self.globalEventMonitor || self.resignActiveObserver ||
        self.becomeActiveObserver || self.windowBecomeKeyObserver) {
        return;
    }

    __weak typeof(self) weakSelf = self;
    NSEventMask mouseMask = NSEventMaskLeftMouseDown | NSEventMaskRightMouseDown | NSEventMaskOtherMouseDown;

    self.localEventMonitor = [NSEvent addLocalMonitorForEventsMatchingMask:mouseMask handler:^NSEvent *(NSEvent *event) {
        QDStatusBarController *strongSelf = weakSelf;
        if (!strongSelf || ![strongSelf isPanelVisible]) {
            return event;
        }
        if ([strongSelf eventIsInsideStatusButton:event] || [strongSelf eventIsInsidePanel:event]) {
            return event;
        }
        [strongSelf closePanel:event];
        return event;
    }];

    self.globalEventMonitor = [NSEvent addGlobalMonitorForEventsMatchingMask:mouseMask handler:^(NSEvent *event) {
        QDStatusBarController *strongSelf = weakSelf;
        if (!strongSelf || ![strongSelf isPanelVisible]) {
            return;
        }
        [strongSelf closePanel:event];
    }];

    self.resignActiveObserver = [[NSNotificationCenter defaultCenter]
        addObserverForName:NSApplicationWillResignActiveNotification
                    object:NSApp
                     queue:[NSOperationQueue mainQueue]
                usingBlock:^(__unused NSNotification *notification) {
                    QDStatusBarController *strongSelf = weakSelf;
                    if ([strongSelf isPanelVisible]) {
                        [strongSelf closePanel:nil];
                    }
                }];

    self.becomeActiveObserver = [[NSNotificationCenter defaultCenter]
        addObserverForName:NSApplicationDidBecomeActiveNotification
                    object:NSApp
                     queue:[NSOperationQueue mainQueue]
                usingBlock:^(__unused NSNotification *notification) {
                    QDStatusBarController *strongSelf = weakSelf;
                    if ([strongSelf isPanelVisible]) {
                        [strongSelf demoteApplicationWindowsKeepingPanelFront];
                    }
                }];

    self.windowBecomeKeyObserver = [[NSNotificationCenter defaultCenter]
        addObserverForName:NSWindowDidBecomeKeyNotification
                    object:nil
                     queue:[NSOperationQueue mainQueue]
                usingBlock:^(NSNotification *notification) {
                    QDStatusBarController *strongSelf = weakSelf;
                    if (!strongSelf || ![strongSelf isPanelVisible]) return;
                    NSWindow *keyWindow = notification.object;
                    if (!keyWindow || keyWindow == strongSelf.panel) {
                        return;
                    }
                    if (keyWindow == strongSelf.statusItem.button.window) return;
                    if (keyWindow.level >= NSStatusWindowLevel) return;
                    [keyWindow orderBack:nil];
                    [strongSelf.panel orderFrontRegardless];
                }];
}

- (void)stopDismissMonitoring {
    if (self.localEventMonitor) {
        [NSEvent removeMonitor:self.localEventMonitor];
        self.localEventMonitor = nil;
    }
    if (self.globalEventMonitor) {
        [NSEvent removeMonitor:self.globalEventMonitor];
        self.globalEventMonitor = nil;
    }
    if (self.resignActiveObserver) {
        [[NSNotificationCenter defaultCenter] removeObserver:self.resignActiveObserver];
        self.resignActiveObserver = nil;
    }
    if (self.becomeActiveObserver) {
        [[NSNotificationCenter defaultCenter] removeObserver:self.becomeActiveObserver];
        self.becomeActiveObserver = nil;
    }
    if (self.windowBecomeKeyObserver) {
        [[NSNotificationCenter defaultCenter] removeObserver:self.windowBecomeKeyObserver];
        self.windowBecomeKeyObserver = nil;
    }
}

- (BOOL)eventIsInsideStatusButton:(NSEvent *)event {
    NSStatusBarButton *button = self.statusItem.button;
    if (!button || event.window != button.window) {
        return NO;
    }
    NSPoint pointInButton = [button convertPoint:event.locationInWindow fromView:nil];
    return NSPointInRect(pointInButton, button.bounds);
}

- (BOOL)eventIsInsidePanel:(NSEvent *)event {
    return event.window == self.panel;
}

#pragma mark - Layout helpers

- (NSTextField *)label:(NSString *)text
              fontSize:(CGFloat)fontSize
                weight:(NSFontWeight)weight
                 color:(NSColor *)color {
    NSTextField *label = [NSTextField labelWithString:text ?: @""];
    label.font = [NSFont systemFontOfSize:fontSize weight:weight];
    label.textColor = color;
    label.lineBreakMode = NSLineBreakByTruncatingTail;
    label.usesSingleLineMode = YES;
    label.drawsBackground = NO;
    label.bordered = NO;
    label.editable = NO;
    return label;
}

- (CGFloat)heightForAccount:(NSDictionary *)account {
    NSArray *windows = [account[@"windows"] isKindOfClass:[NSArray class]] ? account[@"windows"] : @[];
    NSArray *credits = [account[@"resetCredits"] isKindOfClass:[NSArray class]] ? account[@"resetCredits"] : @[];
    NSInteger resetAvailable = [self integerIn:account key:@"resetAvailable" fallback:0];
    CGFloat height = QDCardPad + QDAvatarSize + 12.0; // header + gap
    if (windows.count == 0) {
        if (resetAvailable <= 0) {
            height += 32.0; // empty muted box
        }
    } else {
        NSUInteger count = MIN(windows.count, QDMaxWindows);
        // each window: label(14) + gap4 + bar = QDWindowRowHeight, plus gap 6 between
        height += count * QDWindowRowHeight + MAX(0, (NSInteger)count - 1) * 6.0;
        if (resetAvailable > 0) {
            height += 6.0;
        }
    }
    if (resetAvailable > 0) {
        height += QDResetRowHeight;
        NSUInteger creditRows = MIN(credits.count, QDMaxResetCredits);
        if (creditRows > 0) {
            height += 4.0 + creditRows * QDResetRowHeight + (creditRows - 1) * 2.0;
        }
    }
    height += QDCardPad;
    return height;
}

- (NSView *)buildProviderAvatar:(NSString *)provider palette:(QDPalette)palette size:(CGFloat)size {
    // Match QdProviderAvatar: transparent slot, tinted vector logo scaled inside.
    QDFlippedView *slot = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, size, size)];
    CGFloat iconSize = size * QDProviderIconScale(provider);
    NSImage *logo = QDProviderLogoImage(provider, QDProviderAccent(provider, palette), iconSize);
    if (logo) {
        NSImageView *imageView = [[NSImageView alloc] initWithFrame:NSMakeRect(
            (size - iconSize) / 2.0,
            (size - iconSize) / 2.0,
            iconSize,
            iconSize)];
        imageView.image = logo;
        imageView.imageScaling = NSImageScaleProportionallyUpOrDown;
        imageView.animates = NO;
        imageView.editable = NO;
        [slot addSubview:imageView];
    }
    return slot;
}

/// Plan capsule like QdPlanLabel, at most [maxWidth] wide; nil without a plan or room for one.
- (NSView *)buildPlanBadge:(NSString *)planLabel maxWidth:(CGFloat)maxWidth palette:(QDPalette)palette {
    CGFloat badgeHeight = 16.0;
    CGFloat badgePadX = 8.0;
    if (planLabel.length == 0 || maxWidth <= badgePadX * 2.0) return nil;
    // sizeToFit includes the text field's own insets. Measuring the string
    // alone leaves the field narrower than the glyphs, so AppKit draws "…".
    NSTextField *badgeText = [self label:planLabel
                                fontSize:10.0
                                  weight:NSFontWeightSemibold
                                   color:palette.primary];
    badgeText.translatesAutoresizingMaskIntoConstraints = YES;
    badgeText.lineBreakMode = NSLineBreakByTruncatingTail;
    badgeText.alignment = NSTextAlignmentCenter;
    badgeText.toolTip = planLabel;
    [badgeText sizeToFit];
    CGFloat badgeWidth = MIN(ceil(NSWidth(badgeText.frame)) + badgePadX * 2.0, maxWidth);
    CGFloat textHeight = ceil(NSHeight(badgeText.frame));
    badgeText.frame = NSMakeRect(
        badgePadX,
        floor((badgeHeight - textHeight) / 2.0),
        badgeWidth - badgePadX * 2.0,
        textHeight);
    QDFillView *badge = [[QDFillView alloc] initWithFrame:NSMakeRect(0, 0, badgeWidth, badgeHeight)];
    badge.fillColor = [palette.primary colorWithAlphaComponent:0.16];
    badge.cornerRadius = badgeHeight / 2.0;
    [badge addSubview:badgeText];
    return badge;
}

- (NSView *)buildProviderSwitcher:(NSArray *)filters
                         selected:(NSString *)selected
                            width:(CGFloat)width
                          palette:(QDPalette)palette {
    CGFloat height = QDSwitcherHeight;
    CGFloat inset = QDSwitcherInset;
    CGFloat segmentHeight = height - inset * 2.0;
    CGFloat trackRadius = 6.0;
    CGFloat segmentRadius = 4.0;

    NSFont *font = [NSFont systemFontOfSize:11.0 weight:NSFontWeightMedium];
    NSMutableArray<NSValue *> *frames = [NSMutableArray arrayWithCapacity:filters.count];
    CGFloat x = inset;
    NSUInteger selectedIndex = NSNotFound;
    for (NSUInteger index = 0; index < filters.count; index++) {
        NSDictionary *filter = [filters[index] isKindOfClass:[NSDictionary class]] ? filters[index] : @{};
        NSString *identifier = [self stringIn:filter key:@"id" fallback:@""];
        if ([identifier isEqualToString:selected]) selectedIndex = index;
        NSString *label = [self stringIn:filter key:@"label" fallback:@"All"];
        CGFloat segmentWidth = ceil([label sizeWithAttributes:@{NSFontAttributeName: font}].width) + 16.0;
        NSRect frame = NSMakeRect(x, inset, segmentWidth, segmentHeight);
        [frames addObject:[NSValue valueWithRect:frame]];
        x += segmentWidth;
    }
    if (selectedIndex == NSNotFound) selectedIndex = 0;

    // Rectangular Zed-style tabs, each as wide as its label.
    QDFillView *track = [[QDFillView alloc] initWithFrame:NSMakeRect(0, 0, x + inset, height)];
    track.fillColor = [palette.surfaceMuted colorWithAlphaComponent:0.55];
    track.borderColor = palette.border;
    track.cornerRadius = trackRadius;

    NSRect selectedFrame = filters.count > 0 ? frames[selectedIndex].rectValue : NSZeroRect;
    QDFillView *indicator = [[QDFillView alloc] initWithFrame:selectedFrame];
    indicator.fillColor = palette.surface;
    indicator.borderColor = palette.border;
    indicator.cornerRadius = segmentRadius;
    [track addSubview:indicator];
    self.providerIndicator = indicator;

    for (NSUInteger index = 0; index < filters.count; index++) {
        NSDictionary *filter = [filters[index] isKindOfClass:[NSDictionary class]] ? filters[index] : @{};
        NSString *identifier = [self stringIn:filter key:@"id" fallback:@""];
        NSString *label = [self stringIn:filter key:@"label" fallback:@"All"];
        BOOL active = index == selectedIndex;
        QDPillButton *button = [QDPillButton buttonWithTitle:label
                                                       style:QDButtonStyleSecondary
                                                     palette:palette
                                                      target:self
                                                      action:@selector(providerFilterClicked:)];
        button.providerIdentifier = identifier;
        button.titleFont = font;
        button.restBg = NSColor.clearColor;
        button.hoverBg = NSColor.clearColor;
        // Must stay translucent: buttons draw on top of the selection indicator,
        // so an opaque fill would hide the selected segment while pressed.
        button.pressedBg = [palette.textPrimary colorWithAlphaComponent:QDPressedInkAlpha];
        button.cornerRadius = segmentRadius;
        button.fgColor = active ? palette.textPrimary : palette.textSecondary;
        button.frame = frames[index].rectValue;
        button.toolTip = label;
        [track addSubview:button];
    }
    if (NSWidth(track.frame) <= width) return track;

    // More providers than fit scroll sideways, as in the main window, so labels never overlap.
    QDFilterScrollView *scroll = [[QDFilterScrollView alloc] initWithFrame:NSMakeRect(0, 0, width, height)];
    scroll.documentView = track;
    // An open panel rebuilds for new data; keep the reader's place. Otherwise show the selected filter.
    NSScrollView *previous = self.providerScroll;
    if ([self isPanelVisible] && previous) {
        [track scrollPoint:previous.contentView.bounds.origin];
    } else {
        [track scrollRectToVisible:NSInsetRect(selectedFrame, -inset, 0)];
    }
    [scroll updateFades];
    self.providerScroll = scroll;
    return scroll;
}

- (NSView *)buildUsageWindowRow:(NSDictionary *)window
                          width:(CGFloat)width
                        palette:(QDPalette)palette
               remainingDisplay:(BOOL)remainingDisplay {
    NSInteger usedPct = [self integerIn:window key:@"usedPct" fallback:0];
    NSInteger remainingPct = [self integerIn:window key:@"remainingPct" fallback:0];
    NSString *resetLabel = [self stringIn:window key:@"resetLabel" fallback:@"—"];
    // Color risk always tracks used quota, matching the main app.
    NSColor *fill = QDUsageFill(usedPct, palette);
    NSInteger primaryPct = remainingDisplay ? remainingPct : usedPct;
    NSString *primaryText = remainingDisplay
        ? [NSString stringWithFormat:@"%ld%% left", (long)primaryPct]
        : [NSString stringWithFormat:@"%ld%% used", (long)primaryPct];
    NSString *metaText = [NSString stringWithFormat:@"%@ · %@", primaryText, resetLabel];

    QDFlippedView *row = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, width, QDWindowRowHeight)];
    row.wantsLayer = YES;

    NSFont *metaFont = [NSFont monospacedDigitSystemFontOfSize:11.0 weight:NSFontWeightMedium];
    NSTextField *meta = [self label:metaText
                           fontSize:11.0
                             weight:NSFontWeightMedium
                              color:fill];
    meta.toolTip = [self stringIn:window key:@"resetTooltip" fallback:@""];
    meta.font = metaFont;
    meta.alignment = NSTextAlignmentRight;
    meta.lineBreakMode = NSLineBreakByClipping;
    CGFloat metaWidth = ceil(meta.fittingSize.width);
    metaWidth = MIN(MAX(metaWidth, 1.0), MAX(48.0, width - 56.0));
    CGFloat nameWidth = MAX(48.0, width - metaWidth - 8.0);

    NSTextField *name = [self label:[self stringIn:window key:@"label" fallback:@"Usage"]
                           fontSize:11.0
                             weight:NSFontWeightMedium
                              color:palette.textSecondary];
    name.frame = NSMakeRect(0, 0, nameWidth, 14);
    [row addSubview:name];

    meta.frame = NSMakeRect(width - metaWidth, 0, metaWidth, 14);
    [row addSubview:meta];

    QDProgressBar *bar = [[QDProgressBar alloc] initWithFrame:NSMakeRect(0, 18, width, QDProgressHeight)];
    bar.trackColor = palette.surfaceMuted;
    bar.fillColor = fill;
    bar.progress = primaryPct / 100.0;
    [row addSubview:bar];

    return row;
}

- (NSView *)buildResetCreditsRow:(NSDictionary *)account
                           width:(CGFloat)width
                         palette:(QDPalette)palette {
    BOOL urgent = [self boolIn:account key:@"resetUrgent"];
    NSColor *fill = urgent ? palette.warning : palette.success;
    NSString *resetLabel = [self stringIn:account key:@"resetLabel" fallback:@"Reset available"];
    QDFlippedView *row = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, width, QDResetRowHeight)];
    row.wantsLayer = YES;

    NSFont *metaFont = [NSFont monospacedDigitSystemFontOfSize:11.0 weight:NSFontWeightMedium];
    NSTextField *meta = [self label:resetLabel
                           fontSize:11.0
                             weight:NSFontWeightMedium
                              color:fill];
    meta.toolTip = [self stringIn:account key:@"resetTooltip" fallback:@""];
    meta.font = metaFont;
    meta.alignment = NSTextAlignmentRight;
    meta.lineBreakMode = NSLineBreakByClipping;
    CGFloat metaWidth = ceil(meta.fittingSize.width);
    metaWidth = MIN(MAX(metaWidth, 1.0), MAX(48.0, width - 56.0));
    CGFloat nameWidth = MAX(48.0, width - metaWidth - 8.0);

    NSTextField *name = [self label:@"Reset"
                           fontSize:11.0
                             weight:NSFontWeightMedium
                              color:palette.textSecondary];
    name.frame = NSMakeRect(0, 1, nameWidth, 14);
    [row addSubview:name];

    meta.frame = NSMakeRect(width - metaWidth, 1, metaWidth, 14);
    [row addSubview:meta];
    return row;
}

- (NSView *)buildResetCreditRow:(NSDictionary *)credit
                          width:(CGFloat)width
                        palette:(QDPalette)palette {
    BOOL urgent = [self boolIn:credit key:@"urgent"];
    NSString *titleText = [self stringIn:credit key:@"title" fallback:@"Banked reset"];
    NSString *labelText = [self stringIn:credit key:@"label" fallback:@""];
    QDFlippedView *row = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, width, QDResetRowHeight)];

    NSTextField *meta = [self label:labelText
                           fontSize:11.0
                             weight:NSFontWeightRegular
                              color:urgent ? palette.warning : palette.textTertiary];
    meta.toolTip = [self stringIn:credit key:@"tooltip" fallback:@""];
    meta.font = [NSFont monospacedDigitSystemFontOfSize:11.0 weight:NSFontWeightRegular];
    meta.alignment = NSTextAlignmentRight;
    meta.lineBreakMode = NSLineBreakByClipping;
    CGFloat metaWidth = ceil(meta.fittingSize.width);
    metaWidth = MIN(MAX(metaWidth, 1.0), MAX(48.0, width - 56.0));
    CGFloat nameWidth = MAX(48.0, width - metaWidth - 8.0);

    NSTextField *name = [self label:titleText
                           fontSize:11.0
                             weight:NSFontWeightRegular
                              color:palette.textTertiary];
    name.frame = NSMakeRect(0, 1, nameWidth, 14);
    [row addSubview:name];

    meta.frame = NSMakeRect(width - metaWidth, 1, metaWidth, 14);
    [row addSubview:meta];
    return row;
}

- (NSView *)buildAccountCard:(NSDictionary *)account
                       width:(CGFloat)width
                     palette:(QDPalette)palette
            remainingDisplay:(BOOL)remainingDisplay {
    CGFloat height = [self heightForAccount:account];
    QDAccountCardView *card = [[QDAccountCardView alloc] initWithFrame:NSMakeRect(0, 0, width, height)];
    // The menu-bar panel is the only container. This view only groups one account and tracks hover.
    card.fillColor = NSColor.clearColor;
    card.borderColor = nil;
    card.cornerRadius = 0;
    // Accounts with no usable quota left recede behind usable ones.
    if ([self boolIn:account key:@"exhausted"]) {
        card.alphaValue = 0.5;
    }

    CGFloat contentWidth = width;
    CGFloat y = QDCardPad;

    NSString *provider = [self stringIn:account key:@"provider" fallback:@"CODEX"];
    NSView *avatar = [self buildProviderAvatar:provider palette:palette size:QDAvatarSize];
    avatar.frame = NSMakeRect(0, y, QDAvatarSize, QDAvatarSize);
    [card addSubview:avatar];

    BOOL busy = [self boolIn:account key:@"busy"];
    BOOL refreshable = [self boolIn:account key:@"refreshable"];
    CGFloat titleX = QDAvatarSize + 8.0;
    CGFloat trailing = refreshable ? (QDAccountRefreshSize + QDAccountRefreshGap) : 0.0;
    CGFloat rowWidth = MAX(40.0, width - trailing - titleX);
    NSString *planLabel = [self stringIn:account key:@"planLabel" fallback:@""];
    CGFloat badgeGap = 6.0;
    // Match QdPlanLabel's cap while preserving room for the account title.
    CGFloat badgeMaxWidth = MIN(148.0, MAX(0.0, rowWidth - 40.0 - badgeGap));
    NSView *badge = [self buildPlanBadge:planLabel maxWidth:badgeMaxWidth palette:palette];
    CGFloat badgeWidth = badge ? NSWidth(badge.frame) : 0.0;
    CGFloat badgeReserve = badgeWidth > 0.0 ? badgeWidth + badgeGap : 0.0;
    NSString *titleText = [self stringIn:account key:@"title" fallback:@"Account"];
    NSTextField *title = [self label:titleText
                            fontSize:14.0
                              weight:NSFontWeightSemibold
                               color:palette.textPrimary];
    title.translatesAutoresizingMaskIntoConstraints = YES;
    [title sizeToFit];
    CGFloat titleNatural = ceil(NSWidth(title.frame));
    CGFloat titleLimit = MAX(40.0, rowWidth - badgeReserve);
    CGFloat titleW = MIN(titleNatural, titleLimit);
    CGFloat titleH = 16.0;
    title.frame = NSMakeRect(titleX, y, titleW, titleH);
    [card addSubview:title];

    if (badge != nil) {
        // The title field is taller than its glyphs, so a shared top edge sits
        // the capsule above the email. One point down lands on the cap line.
        [badge setFrameOrigin:NSMakePoint(titleX + titleW + badgeGap, y + 1.0)];
        [card addSubview:badge];
    }

    NSString *statusText = [self stringIn:account key:@"status" fallback:@""];
    if (statusText.length > 0) {
        NSTextField *status = [self label:statusText
                                 fontSize:11.0
                                   weight:NSFontWeightRegular
                                    color:busy ? palette.textSecondary : palette.textTertiary];
        status.frame = NSMakeRect(titleX, y + 16, rowWidth, 14);
        [card addSubview:status];
    }

    if (refreshable) {
        [self addRefreshToCard:card
                       account:account
                         frame:NSMakeRect(width - QDAccountRefreshSize,
                                          y - 1.0,
                                          QDAccountRefreshSize,
                                          QDAccountRefreshSize)
                       palette:palette];
    }

    y += QDAvatarSize + 12.0;

    NSArray *windows = [account[@"windows"] isKindOfClass:[NSArray class]] ? account[@"windows"] : @[];
    NSInteger resetAvailable = [self integerIn:account key:@"resetAvailable" fallback:0];
    if (windows.count == 0) {
        if (resetAvailable <= 0) {
            QDFillView *empty = [[QDFillView alloc] initWithFrame:NSMakeRect(0, y, contentWidth, 32)];
            empty.fillColor = palette.surfaceMuted;
            empty.cornerRadius = 10.0;
            NSTextField *emptyLabel = [self label:[self stringIn:account key:@"emptyLabel" fallback:@"No usage data yet"]
                                         fontSize:11.0
                                           weight:NSFontWeightRegular
                                            color:palette.textSecondary];
            emptyLabel.frame = NSMakeRect(12, 8, contentWidth - 24, 16);
            [empty addSubview:emptyLabel];
            [card addSubview:empty];
        }
    } else {
        NSUInteger count = MIN(windows.count, QDMaxWindows);
        for (NSUInteger i = 0; i < count; i++) {
            NSDictionary *window = [windows[i] isKindOfClass:[NSDictionary class]] ? windows[i] : @{};
            NSView *row = [self buildUsageWindowRow:window
                                              width:contentWidth
                                            palette:palette
                                   remainingDisplay:remainingDisplay];
            row.frame = NSMakeRect(0, y, contentWidth, QDWindowRowHeight);
            [card addSubview:row];
            y += QDWindowRowHeight + (i + 1 < count ? 6.0 : 0.0);
        }
    }

    if (resetAvailable > 0) {
        if (windows.count > 0) {
            y += 6.0;
        }
        NSView *resetRow = [self buildResetCreditsRow:account width:contentWidth palette:palette];
        resetRow.frame = NSMakeRect(0, y, contentWidth, QDResetRowHeight);
        [card addSubview:resetRow];
        y += QDResetRowHeight;

        NSArray *credits = [account[@"resetCredits"] isKindOfClass:[NSArray class]] ? account[@"resetCredits"] : @[];
        NSUInteger creditRows = MIN(credits.count, QDMaxResetCredits);
        for (NSUInteger i = 0; i < creditRows; i++) {
            NSDictionary *credit = [credits[i] isKindOfClass:[NSDictionary class]] ? credits[i] : @{};
            NSView *creditRow = [self buildResetCreditRow:credit width:contentWidth palette:palette];
            y += (i == 0) ? 4.0 : 2.0;
            creditRow.frame = NSMakeRect(0, y, contentWidth, QDResetRowHeight);
            [card addSubview:creditRow];
            y += QDResetRowHeight;
        }
    }

    return card;
}

/// The account's refresh in its header's trailing slot. It shows on hover, while the account
/// refreshes, and while its glyph settles.
- (void)addRefreshToCard:(QDAccountCardView *)card
                 account:(NSDictionary *)account
                   frame:(NSRect)frame
                 palette:(QDPalette)palette {
    BOOL busy = [self boolIn:account key:@"busy"];
    NSString *identifier = [self stringIn:account key:@"id" fallback:@""];
    QDPillButton *refresh = [QDPillButton refreshButtonWithGlyphSize:QDAccountRefreshGlyphSize
                                                             palette:palette
                                                              target:self
                                                              action:@selector(accountRefreshClicked:)];
    refresh.cornerRadius = QDRadiusXs;
    refresh.accountIdentifier = identifier;
    refresh.frame = frame;
    refresh.toolTip = @"Refresh this account";
    refresh.enabled = !busy;
    [card addSubview:refresh];
    card.refreshButton = refresh;
    card.refreshable = YES;
    card.accountBusy = busy;
    [card holdRefreshFor:[self trackSpinOfRefresh:refresh key:identifier busy:busy]];
    [card syncRefreshVisibility];
}

/// Starts, continues, or settles a refresh glyph's spin across rebuilds. Returns how long the glyph
/// keeps settling after its refresh ended, or 0.
- (CFTimeInterval)trackSpinOfRefresh:(QDPillButton *)refresh key:(NSString *)key busy:(BOOL)busy {
    CFTimeInterval now = CACurrentMediaTime();
    QDSpinSession *session = key.length > 0 ? self.spinSessions[key] : nil;
    if (busy) {
        if (!session) {
            session = [[QDSpinSession alloc] init];
            session.startedAt = now;
        }
        session.stoppedAt = 0.0;
        if (key.length > 0) self.builtSpinSessions[key] = session;
        [refresh spinSince:session.startedAt];
        return 0.0;
    }
    if (!session) return 0.0;
    if (session.stoppedAt <= 0.0) session.stoppedAt = now;
    CFTimeInterval left = [refresh settleSpinStartedAt:session.startedAt stoppedAt:session.stoppedAt];
    if (left > 0.0) self.builtSpinSessions[key] = session;
    return left;
}

- (BOOL)isAccountFolded:(NSDictionary *)account {
    if ([self integerIn:account key:@"foldedHiddenCount" fallback:0] <= 0) return NO;
    return ![self.expandedAccounts containsObject:[self stringIn:account key:@"id" fallback:@""]];
}

/// One account in Compact, Fold full, or One line: a one-line header, then one line per window.
/// A folded account keeps only its tightest window, and a click on the account opens or closes it.
- (NSView *)buildDenseAccount:(NSDictionary *)account
                        width:(CGFloat)width
                      palette:(QDPalette)palette
             remainingDisplay:(BOOL)remainingDisplay
                  reserveFold:(BOOL)reserveFold {
    QDAccountCardView *card = [[QDAccountCardView alloc] initWithFrame:NSMakeRect(0, 0, width, 0)];
    card.fillColor = NSColor.clearColor;
    card.borderColor = nil;
    card.cornerRadius = 0;
    if ([self boolIn:account key:@"exhausted"]) {
        card.alphaValue = 0.5;
    }

    NSString *identifier = [self stringIn:account key:@"id" fallback:@""];
    NSInteger hiddenCount = [self integerIn:account key:@"foldedHiddenCount" fallback:0];
    BOOL folded = [self isAccountFolded:account];
    BOOL refreshable = [self boolIn:account key:@"refreshable"];
    CGFloat y = QDDensePadY;

    // Header, right to left: refresh and the fold state keep fixed slots, so rows line up;
    // provider, plan, and email share the rest, and the email gives way first.
    CGFloat right = width - QDAccountRefreshSize - QDAccountRefreshGap;
    if (refreshable) {
        [self addRefreshToCard:card
                       account:account
                         frame:NSMakeRect(width - QDAccountRefreshSize,
                                          y + (QDDenseHeaderHeight - QDAccountRefreshSize) / 2.0,
                                          QDAccountRefreshSize,
                                          QDAccountRefreshSize)
                       palette:palette];
    }
    if (hiddenCount > 0 || reserveFold) {
        right -= QDFoldIndicatorWidth;
        if (hiddenCount > 0) {
            NSView *fold = [self buildFoldIndicator:folded hiddenCount:hiddenCount palette:palette];
            [fold setFrameOrigin:NSMakePoint(right, y)];
            [card addSubview:fold];
        }
        right -= 6.0;
    }

    NSString *provider = [self stringIn:account key:@"provider" fallback:@"CODEX"];
    NSView *avatar = [self buildProviderAvatar:provider palette:palette size:QDDenseAvatarSize];
    avatar.frame = NSMakeRect(0, y + (QDDenseHeaderHeight - QDDenseAvatarSize) / 2.0, QDDenseAvatarSize, QDDenseAvatarSize);
    [card addSubview:avatar];

    CGFloat x = QDDenseAvatarSize + 8.0;
    NSTextField *name = [self label:[self stringIn:account key:@"name" fallback:@"Account"]
                           fontSize:13.0
                             weight:NSFontWeightSemibold
                              color:palette.textPrimary];
    [name sizeToFit];
    CGFloat nameWidth = MIN(ceil(NSWidth(name.frame)), MAX(40.0, right - x));
    name.frame = NSMakeRect(x, y + 2.0, nameWidth, 16.0);
    [card addSubview:name];
    x += nameWidth + 6.0;

    NSView *badge = [self buildPlanBadge:[self stringIn:account key:@"planLabel" fallback:@""]
                                maxWidth:MIN(148.0, right - x - 40.0)
                                 palette:palette];
    if (badge != nil) {
        [badge setFrameOrigin:NSMakePoint(x, y + 2.0)];
        [card addSubview:badge];
        x += NSWidth(badge.frame) + 8.0;
    }

    NSString *subtitle = [self stringIn:account key:@"subtitle" fallback:@""];
    if (subtitle.length > 0 && right - x >= 24.0) {
        NSTextField *email = [self label:subtitle
                                fontSize:12.0
                                  weight:NSFontWeightRegular
                                   color:palette.textTertiary];
        email.frame = NSMakeRect(x, y + 2.0, right - x, 16.0);
        [card addSubview:email];
    }
    y += QDDenseHeaderHeight;

    NSString *alert = [self stringIn:account key:@"alert" fallback:@""];
    if (alert.length > 0) {
        y += QDDenseRowGap;
        NSTextField *alertLabel = [self label:alert
                                     fontSize:11.0
                                       weight:NSFontWeightRegular
                                        color:palette.warning];
        alertLabel.frame = NSMakeRect(0, y, width, 14.0);
        [card addSubview:alertLabel];
        y += 14.0;
    }
    y += QDDenseBodyGap;

    NSArray *windows = [account[@"windows"] isKindOfClass:[NSArray class]] ? account[@"windows"] : @[];
    NSInteger resetAvailable = [self integerIn:account key:@"resetAvailable" fallback:0];
    if (windows.count == 0 && resetAvailable <= 0) {
        QDFillView *empty = [[QDFillView alloc] initWithFrame:NSMakeRect(0, y, width, 24.0)];
        empty.fillColor = palette.surfaceMuted;
        empty.cornerRadius = 6.0;
        NSTextField *emptyLabel = [self label:[self stringIn:account key:@"emptyLabel" fallback:@"No usage data yet"]
                                     fontSize:11.0
                                       weight:NSFontWeightRegular
                                        color:palette.textSecondary];
        emptyLabel.frame = NSMakeRect(8, 5, width - 16, 14);
        [empty addSubview:emptyLabel];
        [card addSubview:empty];
        y += 24.0;
    } else if (folded) {
        NSInteger tightestIndex = [self integerIn:account key:@"tightestIndex" fallback:-1];
        if (tightestIndex >= 0 && tightestIndex < (NSInteger)windows.count) {
            NSDictionary *window = [windows[tightestIndex] isKindOfClass:[NSDictionary class]] ? windows[tightestIndex] : @{};
            NSView *row = [self buildDenseWindowRow:window
                                              label:[self stringIn:account key:@"foldedLabel" fallback:@""]
                                              width:width
                                            palette:palette
                                   remainingDisplay:remainingDisplay];
            [row setFrameOrigin:NSMakePoint(0, y)];
            [card addSubview:row];
            y += QDDenseRowHeight;
        }
    } else {
        for (NSUInteger i = 0; i < windows.count; i++) {
            NSDictionary *window = [windows[i] isKindOfClass:[NSDictionary class]] ? windows[i] : @{};
            if (i > 0) y += QDDenseRowGap;
            NSView *row = [self buildDenseWindowRow:window
                                              label:nil
                                              width:width
                                            palette:palette
                                   remainingDisplay:remainingDisplay];
            [row setFrameOrigin:NSMakePoint(0, y)];
            [card addSubview:row];
            y += QDDenseRowHeight;
        }
        if (resetAvailable > 0) {
            if (windows.count > 0) y += 4.0;
            NSView *resetRow = [self buildResetCreditsRow:account width:width palette:palette];
            resetRow.frame = NSMakeRect(0, y, width, QDResetRowHeight);
            [card addSubview:resetRow];
            y += QDResetRowHeight;

            NSArray *credits = [account[@"resetCredits"] isKindOfClass:[NSArray class]] ? account[@"resetCredits"] : @[];
            NSUInteger creditRows = MIN(credits.count, QDMaxResetCredits);
            for (NSUInteger i = 0; i < creditRows; i++) {
                NSDictionary *credit = [credits[i] isKindOfClass:[NSDictionary class]] ? credits[i] : @{};
                NSView *creditRow = [self buildResetCreditRow:credit width:width palette:palette];
                y += (i == 0) ? 4.0 : 2.0;
                creditRow.frame = NSMakeRect(0, y, width, QDResetRowHeight);
                [card addSubview:creditRow];
                y += QDResetRowHeight;
            }
        }
    }
    y += QDDensePadY;

    card.frame = NSMakeRect(0, 0, width, y);
    if (hiddenCount > 0) {
        __weak QDStatusBarController *weakSelf = self;
        card.onToggle = ^{
            // Rebuilding replaces this view, so let its click finish first.
            dispatch_async(dispatch_get_main_queue(), ^{
                [weakSelf toggleAccountFold:identifier];
            });
        };
    }
    return card;
}

/// One window on one line: label, bar, value, and time to reset, in columns every row shares.
- (NSView *)buildDenseWindowRow:(NSDictionary *)window
                          label:(NSString *)labelText
                          width:(CGFloat)width
                        palette:(QDPalette)palette
               remainingDisplay:(BOOL)remainingDisplay {
    NSInteger usedPct = [self integerIn:window key:@"usedPct" fallback:0];
    NSInteger remainingPct = [self integerIn:window key:@"remainingPct" fallback:0];
    NSInteger shownPct = remainingDisplay ? remainingPct : usedPct;
    BOOL quiet = [self boolIn:window key:@"quiet"];
    // Warnings follow the bar; an untouched window reads gray and anything else bright.
    NSColor *valueColor = usedPct >= 70 ? QDUsageFill(usedPct, palette)
                                        : (quiet ? palette.textTertiary : palette.textPrimary);

    QDFlippedView *row = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, width, QDDenseRowHeight)];
    CGFloat resetX = width - QDDenseResetWidth;
    CGFloat valueX = resetX - QDDenseColumnGap - QDDenseValueWidth;
    CGFloat barX = valueX - QDDenseColumnGap - QDDenseBarWidth;
    CGFloat textY = (QDDenseRowHeight - 14.0) / 2.0;

    NSTextField *name = [self label:labelText.length > 0 ? labelText : [self stringIn:window key:@"label" fallback:@"Usage"]
                           fontSize:11.0
                             weight:NSFontWeightMedium
                              color:palette.textSecondary];
    name.frame = NSMakeRect(0, textY, MAX(40.0, barX - QDDenseColumnGap), 14.0);
    [row addSubview:name];

    QDProgressBar *bar = [[QDProgressBar alloc] initWithFrame:NSMakeRect(
        barX, (QDDenseRowHeight - QDProgressHeight) / 2.0, QDDenseBarWidth, QDProgressHeight)];
    bar.trackColor = palette.surfaceMuted;
    bar.fillColor = QDUsageFill(usedPct, palette);
    bar.progress = shownPct / 100.0;
    [row addSubview:bar];

    NSString *valueText = remainingDisplay
        ? [NSString stringWithFormat:@"%ld%% left", (long)shownPct]
        : [NSString stringWithFormat:@"%ld%% used", (long)shownPct];
    NSTextField *value = [self label:valueText fontSize:11.0 weight:NSFontWeightMedium color:valueColor];
    value.font = [NSFont monospacedDigitSystemFontOfSize:11.0 weight:quiet ? NSFontWeightMedium : NSFontWeightSemibold];
    value.alignment = NSTextAlignmentRight;
    value.lineBreakMode = NSLineBreakByClipping;
    value.frame = NSMakeRect(valueX, textY, QDDenseValueWidth, 14.0);
    [row addSubview:value];

    NSString *resetText = [self stringIn:window key:@"compactResetLabel" fallback:@""];
    if (resetText.length > 0) {
        NSTextField *reset = [self label:resetText fontSize:11.0 weight:NSFontWeightRegular color:palette.textTertiary];
        reset.font = [NSFont monospacedDigitSystemFontOfSize:11.0 weight:NSFontWeightRegular];
        reset.alignment = NSTextAlignmentRight;
        reset.lineBreakMode = NSLineBreakByClipping;
        reset.toolTip = [self stringIn:window key:@"resetTooltip" fallback:@""];
        reset.frame = NSMakeRect(resetX, textY, QDDenseResetWidth, 14.0);
        [row addSubview:reset];
    }
    return row;
}

/// "+N ⌄" while folded, "⌃" once open. The whole account takes the click; this only shows the state.
- (NSView *)buildFoldIndicator:(BOOL)folded hiddenCount:(NSInteger)hiddenCount palette:(QDPalette)palette {
    QDFlippedView *view = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, QDFoldIndicatorWidth, QDDenseHeaderHeight)];
    CGFloat chevronSize = 10.0;
    CGFloat chevronX = QDFoldIndicatorWidth - chevronSize;
    if (@available(macOS 11.0, *)) {
        NSImage *chevron = [NSImage imageWithSystemSymbolName:folded ? @"chevron.down" : @"chevron.up"
                                     accessibilityDescription:nil];
        chevron = [chevron imageWithSymbolConfiguration:
            [NSImageSymbolConfiguration configurationWithPointSize:9.0 weight:NSFontWeightSemibold]];
        if (chevron) {
            NSImageView *imageView = [NSImageView imageViewWithImage:chevron];
            imageView.contentTintColor = palette.textTertiary;
            imageView.imageScaling = NSImageScaleProportionallyDown;
            imageView.frame = NSMakeRect(chevronX, (QDDenseHeaderHeight - chevronSize) / 2.0, chevronSize, chevronSize);
            [view addSubview:imageView];
        }
    }
    if (folded) {
        NSTextField *count = [self label:[NSString stringWithFormat:@"+%ld", (long)hiddenCount]
                                fontSize:11.0
                                  weight:NSFontWeightMedium
                                   color:palette.textTertiary];
        count.font = [NSFont monospacedDigitSystemFontOfSize:11.0 weight:NSFontWeightMedium];
        count.alignment = NSTextAlignmentRight;
        count.frame = NSMakeRect(0, (QDDenseHeaderHeight - 14.0) / 2.0, chevronX - 2.0, 14.0);
        [view addSubview:count];
    }
    return view;
}

- (void)addFullWidthTearAtY:(CGFloat)midY color:(NSColor *)color toView:(NSView *)view {
    CGFloat markHeight = 4.0;
    QDTearMarkView *mark = [[QDTearMarkView alloc] initWithFrame:NSMakeRect(
        0, midY - markHeight / 2.0, QDPanelWidth, markHeight)];
    mark.dashColor = color;
    [view addSubview:mark];
}

/// Cards shows at most four accounts; the denser layouts have room for all of them.
- (NSUInteger)shownAccountCount:(NSArray *)accounts {
    return QDIsDenseLayout(self.state) ? accounts.count : MIN(accounts.count, QDMaxAccounts);
}

/// The account in the panel's layout, sized to its content.
- (NSView *)buildAccount:(NSDictionary *)account
                   width:(CGFloat)width
                 palette:(QDPalette)palette
        remainingDisplay:(BOOL)remainingDisplay {
    if (!QDIsDenseLayout(self.state)) {
        return [self buildAccountCard:account width:width palette:palette remainingDisplay:remainingDisplay];
    }
    return [self buildDenseAccount:account
                             width:width
                           palette:palette
                  remainingDisplay:remainingDisplay
                       reserveFold:[QDLayoutName(self.state) isEqualToString:@"OneLine"]];
}

- (CGFloat)heightForAccountsContent:(NSArray *)accounts moreAccounts:(NSInteger)moreAccounts {
    if (accounts.count == 0) {
        return QDEmptyContentHeight;
    }
    NSUInteger count = MIN(accounts.count, QDMaxAccounts);
    CGFloat totalHeight = 0;
    for (NSUInteger i = 0; i < count; i++) {
        NSDictionary *account = [accounts[i] isKindOfClass:[NSDictionary class]] ? accounts[i] : @{};
        totalHeight += [self heightForAccount:account];
    }
    if (moreAccounts > 0) {
        totalHeight += QDAccountGap + 16.0;
    }
    return totalHeight;
}

- (void)rebuildPanelContent {
    // An open panel rebuilds for new data and for folds; keep the reader's place in the list.
    CGFloat previousScrollY = [self isPanelVisible] && self.accountsScroll
        ? NSMinY(self.accountsScroll.contentView.bounds)
        : 0.0;
    BOOL darkTheme = QDResolveDarkTheme(self.state);
    QDPalette palette = QDPaletteForDark(darkTheme);
    NSColor *dashColor = [palette.textTertiary colorWithAlphaComponent:0.8];
    // Same ink as the type, barely there, so the cap reads in both themes.
    NSColor *bandColor = [palette.textPrimary colorWithAlphaComponent:darkTheme ? 0.07 : 0.05];

    CGFloat contentWidth = QDPanelWidth - QDOuterPad * 2.0;
    NSArray *accounts = [self arrayForKey:@"accounts"];
    NSArray *providerFilters = [self arrayForKey:@"providerFilters"];
    BOOL showsProviderSwitcher = providerFilters.count > 1;
    NSInteger moreAccounts = [self integerForKey:@"moreAccounts" fallback:0];
    CGFloat intrinsicContentHeight = [self heightForAccountsContent:accounts moreAccounts:moreAccounts];

    // Filter row + refresh; leftover budget is the scrollable content max.
    CGFloat headerButtonSize = 28.0;
    CGFloat headerGap = 8.0;
    CGFloat headerHeight = QDOuterPad + QDSwitcherHeight + QDSectionGap;
    CGFloat footerHeight = QDSectionGap + QDButtonHeight + QDFooterBottomPad;
    CGFloat maxContentHeight = MAX(80.0, QDPanelMaxHeight - headerHeight - footerHeight);
    CGFloat contentHeight = MIN(intrinsicContentHeight, maxContentHeight);
    CGFloat panelHeight = headerHeight + contentHeight + footerHeight;

    QDFillView *root = [[QDFillView alloc] initWithFrame:NSMakeRect(0, 0, QDPanelWidth, panelHeight)];
#if QD_DEBUG_LAYOUT
    root.fillColor = QDHex(0xC026C0);
#else
    root.fillColor = palette.backgroundElevated;
#endif
    root.cornerRadius = 10.0;
    root.autoresizingMask = NSViewNotSizable;

#if QD_DEBUG_LAYOUT
    QDFillView *dbgStrip = [[QDFillView alloc] initWithFrame:NSMakeRect(0, headerHeight - 18, QDPanelWidth, 18)];
    dbgStrip.fillColor = QDHex(0xEF4444);
    [root addSubview:dbgStrip];
    NSTextField *dbgLabel = [self label:[NSString stringWithFormat:@"DBG %@ — if missing, old dylib still loaded", QDStatusBarBuildId]
                               fontSize:10.0
                                 weight:NSFontWeightBold
                                  color:QDHex(0xFFFFFF)];
    dbgLabel.frame = NSMakeRect(8, headerHeight - 17, QDPanelWidth - 16, 16);
    [root addSubview:dbgLabel];
#endif

    // Header: provider filter on the left, refresh on the far right.
#if QD_DEBUG_LAYOUT
    QDFillView *headerBg = [[QDFillView alloc] initWithFrame:NSMakeRect(0, 0, QDPanelWidth, headerHeight - 18)];
    headerBg.fillColor = QDHex(0x2563EB);
    [root addSubview:headerBg];
#endif

    self.builtSpinSessions = [NSMutableDictionary dictionary];
    BOOL refreshBusy = [self boolForKey:@"refreshBusy"];
    QDPillButton *refresh = [QDPillButton refreshButtonWithGlyphSize:QDHeaderRefreshGlyphSize
                                                             palette:palette
                                                              target:self
                                                              action:@selector(refreshClicked:)];
    refresh.frame = NSMakeRect(
        QDPanelWidth - QDOuterPad - headerButtonSize,
        QDOuterPad,
        headerButtonSize,
        headerButtonSize);
    refresh.enabled = [self boolForKey:@"refreshEnabled"] && !refreshBusy;
    refresh.toolTip = @"Refresh";
    [self trackSpinOfRefresh:refresh key:QDHeaderRefreshKey busy:refreshBusy];

    if (showsProviderSwitcher) {
        CGFloat switcherWidth = contentWidth - headerButtonSize - headerGap;
        NSView *switcher = [self buildProviderSwitcher:providerFilters
                                              selected:[self stringForKey:@"selectedProvider" fallback:@""]
                                                 width:switcherWidth
                                               palette:palette];
        [switcher setFrameOrigin:NSMakePoint(QDOuterPad, QDOuterPad)];
        [root addSubview:switcher];
    } else {
        self.providerIndicator = nil;
    }
    [root addSubview:refresh];

    CGFloat contentTop = headerHeight;

    if (accounts.count == 0) {
        QDFlippedView *empty = [[QDFlippedView alloc] initWithFrame:NSMakeRect(QDOuterPad, contentTop, contentWidth, contentHeight)];
#if QD_DEBUG_LAYOUT
        empty.wantsLayer = YES;
        empty.layer.backgroundColor = QDHex(0xEAB308).CGColor;
#endif
        NSTextField *emptyTitle = [self label:@"No usage data yet"
                                     fontSize:16.0
                                       weight:NSFontWeightSemibold
                                        color:palette.textPrimary];
        emptyTitle.alignment = NSTextAlignmentCenter;
        emptyTitle.frame = NSMakeRect(0, contentHeight / 2.0 - 28, contentWidth, 22);
        [empty addSubview:emptyTitle];

        NSTextField *emptyBody = [self label:@"Add an account in QuotaDog to show live usage here."
                                    fontSize:12.0
                                      weight:NSFontWeightRegular
                                       color:palette.textSecondary];
        emptyBody.alignment = NSTextAlignmentCenter;
        emptyBody.usesSingleLineMode = NO;
        emptyBody.maximumNumberOfLines = 2;
        emptyBody.frame = NSMakeRect(20, contentHeight / 2.0 - 4, contentWidth - 40, 36);
        [empty addSubview:emptyBody];
        [root addSubview:empty];
    } else {
        NSUInteger count = [self shownAccountCount:accounts];
        QDFlippedView *document = [[QDFlippedView alloc] initWithFrame:NSMakeRect(0, 0, QDPanelWidth, intrinsicContentHeight)];
        document.wantsLayer = YES;
#if QD_DEBUG_LAYOUT
        document.layer.backgroundColor = QDHex(0xCA8A04).CGColor;
#endif

        BOOL remainingDisplay = QDIsRemainingDisplayMode(self.state);
        CGFloat cursor = 0;
        NSMutableArray<NSNumber *> *tearOffsets = [NSMutableArray arrayWithCapacity:count];
        for (NSUInteger i = 0; i < count; i++) {
            NSDictionary *account = [accounts[i] isKindOfClass:[NSDictionary class]] ? accounts[i] : @{};
            NSView *card = [self buildAccount:account
                                        width:contentWidth
                                      palette:palette
                             remainingDisplay:remainingDisplay];
            CGFloat h = NSHeight(card.frame);
            card.frame = NSMakeRect(QDOuterPad, cursor, contentWidth, h);
            [document addSubview:card];
            cursor += h;
            if (i + 1 < count) {
                [tearOffsets addObject:@(cursor)];
            }
        }
        // Added after the accounts so the rule paints across the full panel, including the side padding.
        for (NSNumber *offset in tearOffsets) {
            [self addFullWidthTearAtY:offset.doubleValue color:dashColor toView:document];
        }

        if (moreAccounts > 0) {
            cursor += QDAccountGap;
            NSString *moreText = moreAccounts == 1
                ? @"+1 more account in QuotaDog"
                : [NSString stringWithFormat:@"+%ld more accounts in QuotaDog", (long)moreAccounts];
            NSTextField *more = [self label:moreText
                                   fontSize:11.0
                                     weight:NSFontWeightRegular
                                      color:palette.textTertiary];
            more.frame = NSMakeRect(QDOuterPad, cursor, contentWidth, 16);
            [document addSubview:more];
            cursor += 16.0;
        }

        CGFloat builtHeight = MAX(cursor, 1.0);
        document.frame = NSMakeRect(0, 0, QDPanelWidth, builtHeight);
        contentHeight = MIN(builtHeight, maxContentHeight);
        panelHeight = headerHeight + contentHeight + footerHeight;
        root.frame = NSMakeRect(0, 0, QDPanelWidth, panelHeight);

        if (builtHeight > contentHeight + 0.5) {
            NSScrollView *scroll = [[NSScrollView alloc] initWithFrame:NSMakeRect(0, contentTop, QDPanelWidth, contentHeight)];
#if QD_DEBUG_LAYOUT
            scroll.drawsBackground = YES;
            scroll.backgroundColor = QDHex(0xEAB308);
#else
            scroll.drawsBackground = NO;
#endif
            scroll.hasVerticalScroller = YES;
            scroll.hasHorizontalScroller = NO;
            scroll.autohidesScrollers = YES;
            scroll.scrollerStyle = NSScrollerStyleOverlay;
            scroll.automaticallyAdjustsContentInsets = NO;
            scroll.borderType = NSNoBorder;
            scroll.documentView = document;
            [document scrollPoint:NSMakePoint(0, previousScrollY)];
            [root addSubview:scroll];
            self.accountsScroll = scroll;
        } else {
            document.frame = NSMakeRect(0, contentTop, QDPanelWidth, builtHeight);
#if QD_DEBUG_LAYOUT
            QDFillView *contentBg = [[QDFillView alloc] initWithFrame:document.frame];
            contentBg.fillColor = QDHex(0xEAB308);
            [root addSubview:contentBg];
#endif
            [root addSubview:document];
        }
    }

    // Footer: quiet text actions — don't compete with account cards.
    CGFloat footerTop = contentTop + contentHeight + QDSectionGap;
    NSString *openHideTitle = @"Open app";
    QDPillButton *openHide = [QDPillButton buttonWithTitle:openHideTitle
                                                     style:QDButtonStyleSecondary
                                                   palette:palette
                                                    target:self
                                                    action:@selector(openHideClicked:)];
    openHide.fgColor = palette.primary;
    openHide.frame = NSMakeRect(QDOuterPad, footerTop, 72.0, QDButtonHeight);
    [root addSubview:openHide];

    QDPillButton *quit = [QDPillButton buttonWithTitle:@"Quit"
                                                 style:QDButtonStyleGhost
                                               palette:palette
                                                target:self
                                                action:@selector(quitClicked:)];
    quit.frame = NSMakeRect(QDPanelWidth - QDOuterPad - 56.0, footerTop, 56.0, QDButtonHeight);
    [root addSubview:quit];

#if QD_DEBUG_LAYOUT
    CGFloat footerBlockHeight = NSMaxY(quit.frame) - (footerTop - QDSectionGap) + QDFooterBottomPad;
    QDFillView *footerBg = [[QDFillView alloc] initWithFrame:NSMakeRect(
        0, footerTop - QDSectionGap, QDPanelWidth, footerBlockHeight)];
    footerBg.fillColor = QDHex(0x06B6D4);
    [root addSubview:footerBg];
    [root addSubview:openHide];
    [root addSubview:quit];
    QDLog(@"footerTop=%.1f footerBlockH=%.1f open=%@ quit=%@ contentH=%.1f",
          footerTop, footerBlockHeight,
          NSStringFromRect(openHide.frame), NSStringFromRect(quit.frame),
          contentHeight);
#endif

    panelHeight = NSMaxY(quit.frame) + QDFooterBottomPad;
    NSSize size = NSMakeSize(QDPanelWidth, panelHeight);

#if !QD_DEBUG_LAYOUT
    // Header and footer are the bound edges of the note: a quiet wash, then the same tear as between accounts.
    QDFillView *headerBand = [[QDFillView alloc] initWithFrame:NSMakeRect(0, 0, QDPanelWidth, headerHeight)];
    headerBand.fillColor = bandColor;
    headerBand.cornerRadius = 0;
    [root addSubview:headerBand positioned:NSWindowBelow relativeTo:nil];

    CGFloat footerBandY = contentTop + contentHeight;
    QDFillView *footerBand = [[QDFillView alloc] initWithFrame:NSMakeRect(0, footerBandY, QDPanelWidth, size.height - footerBandY)];
    footerBand.fillColor = bandColor;
    footerBand.cornerRadius = 0;
    [root addSubview:footerBand positioned:NSWindowBelow relativeTo:nil];

    [self addFullWidthTearAtY:headerHeight color:dashColor toView:root];
    [self addFullWidthTearAtY:footerBandY color:dashColor toView:root];
#endif
    root.frame = NSMakeRect(0, 0, size.width, size.height);
#if QD_DEBUG_LAYOUT
    root.fillColor = QDHex(0xC026C0);
#endif
    root.appearance = darkTheme
        ? [NSAppearance appearanceNamed:NSAppearanceNameDarkAqua]
        : [NSAppearance appearanceNamed:NSAppearanceNameAqua];

    self.panelSize = size;
    self.spinSessions = self.builtSpinSessions;
    self.builtSpinSessions = nil;
    self.panel.contentView = root;
    [self configurePanelAppearance:darkTheme];

    if ([self isPanelVisible]) {
        NSRect frame = self.panel.frame;
        CGFloat top = NSMaxY(frame);
        frame.size = size;
        frame.origin.y = top - size.height;
        [self.panel setFrame:frame display:YES];
    } else {
        [self.panel setContentSize:size];
    }

#if QD_DEBUG_LAYOUT
    QDLog(@"rebuild build=%@ accounts=%lu contentH=%.1f size=%.0fx%.0f panelFrame=%@ contentView=%@ dark=%d",
          QDStatusBarBuildId,
          (unsigned long)accounts.count,
          contentHeight,
          size.width, size.height,
          NSStringFromRect(self.panel.frame),
          NSStringFromRect(root.frame),
          darkTheme);
#endif
}

#pragma mark - JSON helpers

- (NSString *)stringForKey:(NSString *)key fallback:(NSString *)fallback {
    return [self stringIn:self.state key:key fallback:fallback];
}

- (NSString *)stringIn:(NSDictionary *)dictionary key:(NSString *)key fallback:(NSString *)fallback {
    id value = dictionary[key];
    return [value isKindOfClass:[NSString class]] ? value : fallback;
}

- (NSArray *)arrayForKey:(NSString *)key {
    id value = self.state[key];
    return [value isKindOfClass:[NSArray class]] ? value : @[];
}

- (NSInteger)integerForKey:(NSString *)key fallback:(NSInteger)fallback {
    return [self integerIn:self.state key:key fallback:fallback];
}

- (NSInteger)integerIn:(NSDictionary *)dictionary key:(NSString *)key fallback:(NSInteger)fallback {
    id value = dictionary[key];
    return [value respondsToSelector:@selector(integerValue)] ? [value integerValue] : fallback;
}

- (BOOL)boolForKey:(NSString *)key {
    return [self boolIn:self.state key:key];
}

- (BOOL)boolIn:(NSDictionary *)dictionary key:(NSString *)key {
    id value = dictionary[key];
    return [value respondsToSelector:@selector(boolValue)] ? [value boolValue] : NO;
}

@end

#pragma mark - C API

void *qd_statusbar_create(QDActionCallback onRefresh,
                          QDActionCallback onShow,
                          QDActionCallback onOpenHide,
                          QDActionCallback onQuit,
                          QDProviderCallback onSelectProvider,
                          QDAccountCallback onRefreshAccount) {
    __block QDStatusBarController *controller = nil;
    void (^create)(void) = ^{
        controller = [[QDStatusBarController alloc] initWithRefresh:onRefresh
                                                               show:onShow
                                                           openHide:onOpenHide
                                                               quit:onQuit
                                                     selectProvider:onSelectProvider
                                                     refreshAccount:onRefreshAccount];
    };
    if ([NSThread isMainThread]) {
        create();
    } else {
        dispatch_sync(dispatch_get_main_queue(), create);
    }
    return (__bridge_retained void *)controller;
}

void qd_statusbar_update(void *handle, const char *json) {
    if (!handle) return;
    QDStatusBarController *controller = (__bridge QDStatusBarController *)handle;
    NSString *jsonString = json ? [NSString stringWithUTF8String:json] : @"{}";
    dispatch_async(dispatch_get_main_queue(), ^{
        [controller updateWithJSONString:jsonString ?: @"{}"];
    });
}

void qd_statusbar_dispose(void *handle) {
    if (!handle) return;
    void (^dispose)(void) = ^{
        // Transfer ownership inside the main-queue block so ARC also runs the
        // final release/dealloc here, not on the calling JVM AWT thread.
        QDStatusBarController *controller = (__bridge_transfer QDStatusBarController *)handle;
        controller.providerSelectionGeneration += 1;
        controller.onRefresh = NULL;
        controller.onShow = NULL;
        controller.onOpenHide = NULL;
        controller.onQuit = NULL;
        controller.onSelectProvider = NULL;
        controller.onRefreshAccount = NULL;
        controller.pendingProviderSelection = nil;
        [controller closePanel:nil];
        [[NSStatusBar systemStatusBar] removeStatusItem:controller.statusItem];
        controller.statusItem = nil;
    };
    if ([NSThread isMainThread]) {
        dispose();
    } else {
        dispatch_sync(dispatch_get_main_queue(), dispose);
    }
}

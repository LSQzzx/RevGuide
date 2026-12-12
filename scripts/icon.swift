import AppKit
let target = CommandLine.arguments[1]
for size in [16,32,128,256,512] {
    for scale in [1,2] {
        let width = size*scale
        let rep = NSBitmapImageRep(bitmapDataPlanes:nil,pixelsWide:width,pixelsHigh:width,bitsPerSample:8,samplesPerPixel:4,hasAlpha:true,isPlanar:false,colorSpaceName:.deviceRGB,bytesPerRow:0,bitsPerPixel:0)!
        NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep:rep)
        NSGraphicsContext.current!.cgContext.scaleBy(x:CGFloat(width)/1024,y:CGFloat(width)/1024)
        let shape = NSBezierPath(roundedRect:NSRect(x:84,y:84,width:856,height:856),xRadius:194,yRadius:194)
        NSGradient(starting:NSColor(red:0.17,green:0.25,blue:0.34,alpha:1),ending:NSColor(red:0.06,green:0.09,blue:0.14,alpha:1))!.draw(in:shape,angle:-90)
        let blue = NSColor(red:0.50,green:0.77,blue:0.98,alpha:1)
        blue.setStroke()
        let route = NSBezierPath()
        route.move(to: NSPoint(x:310,y:290))
        route.line(to: NSPoint(x:310,y:740))
        route.line(to: NSPoint(x:563,y:740))
        route.curve(to:NSPoint(x:563,y:484),controlPoint1:NSPoint(x:737,y:740),controlPoint2:NSPoint(x:737,y:484))
        route.line(to: NSPoint(x:465,y:484))
        route.line(to: NSPoint(x:676,y:282))
        route.lineWidth=78
        route.lineJoinStyle = .round
        route.lineCapStyle = .round
        route.stroke()
        NSColor(red:0.99,green:0.78,blue:0.41,alpha:1).setFill()
        NSBezierPath(ovalIn:NSRect(x:603,y:209,width:146,height:146)).fill()
        NSGraphicsContext.current = nil
        let suffix=scale==2 ? "@2x":""
        let url=URL(fileURLWithPath:target+"/icon_\(size)x\(size)\(suffix).png")
        try rep.representation(using:.png,properties:[:])!.write(to:url)
    }
}

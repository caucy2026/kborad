"""Read only the menu chevron, never clipboard text; fail closed on unknown pixels."""
def toolbar_expanded(image, rect):
    l,t,_,_=rect
    crop=image.convert('RGB').crop((l+30,t+30,l+66,t+66))
    points=[(x,y) for y in range(36) for x in range(36)
            if max(crop.getpixel((x,y)))<110]
    if not 25<=len(points)<=220:raise ValueError('Toolbar chevron missing/ambiguous')
    ys=[y for _,y in points];lo,hi=min(ys),max(ys);height=hi-lo+1
    if not 14<=height<=30:raise ValueError('Unexpected toolbar icon geometry')
    center=[x for x,y in points if abs(y-(lo+hi)/2)<=2]
    ends=[x for x,y in points if y<=lo+3 or y>=hi-3]
    if not center or not ends:raise ValueError('Incomplete chevron pixels')
    bend=sum(center)/len(center)-sum(ends)/len(ends)
    if abs(bend)<3:raise ValueError('Unrecognized toolbar icon')
    return bend<0
